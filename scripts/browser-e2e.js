/**
 * 浏览器端到端验证：用 Chrome DevTools Protocol 驱动真实浏览器，
 * 把演示页从「登录 -> 选时段 -> 提交 -> 管理员审批 -> 取消」完整点一遍。
 *
 * 不依赖任何 npm 包：Node 24 自带 fetch 与 WebSocket。
 * 前提：Chrome 已以 --headless=new --remote-debugging-port=<PORT> 启动。
 */
const fs = require("fs");
const path = require("path");

const CDP_PORT = Number(process.env.LAB_CDP_PORT || 9223);
const APP = process.env.LAB_APP || "http://127.0.0.1:8081";
const SHOT = process.env.LAB_SHOT || path.join(__dirname, "..", "docs", "screenshot-lab.png");

function sleep(ms) {
  return new Promise((r) => setTimeout(r, ms));
}

async function main() {
  const ver = await fetch(`http://127.0.0.1:${CDP_PORT}/json/version`).then((r) => r.json());
  console.log("浏览器:", ver.Browser);

  // 必须连"页面"这个 target，浏览器级 socket 上没有 Page 域
  const targets = await fetch(`http://127.0.0.1:${CDP_PORT}/json/list`).then((r) => r.json());
  let page = targets.find((t) => t.type === "page");
  if (!page) {
    await fetch(`http://127.0.0.1:${CDP_PORT}/json/new?about:blank`);
    await sleep(600);
    const again = await fetch(`http://127.0.0.1:${CDP_PORT}/json/list`).then((r) => r.json());
    page = again.find((t) => t.type === "page");
  }
  console.log("页面 target:", page.url);
  const ws = new WebSocket(page.webSocketDebuggerUrl);
  const pending = new Map();
  let seq = 0;

  ws.addEventListener("message", (ev) => {
    const msg = JSON.parse(ev.data);
    if (msg.id && pending.has(msg.id)) {
      const p = pending.get(msg.id);
      pending.delete(msg.id);
      if (msg.error) p.reject(new Error(JSON.stringify(msg.error)));
      else p.resolve(msg.result);
    }
  });

  await new Promise((resolve, reject) => {
    ws.addEventListener("open", resolve, { once: true });
    ws.addEventListener("error", reject, { once: true });
  });

  const send = (method, params = {}) =>
    new Promise((resolve, reject) => {
      const id = ++seq;
      pending.set(id, { resolve, reject });
      ws.send(JSON.stringify({ id, method, params }));
    });

  await send("Page.enable");
  await send("Runtime.enable");

  await send("Page.navigate", { url: APP + "/" });
  await sleep(2200);

  const script = `(async () => {
    const out = {};
    window.alert = () => {};
    window.confirm = () => true;
    // 每次跑用唯一标记，避免和历史遗留记录混淆
    const tag = '端到端测试 ' + Date.now();
    out.tag = tag;

    // 1. 学生登录
    await doLogin('alice', '123456');
    out.user = state.me ? state.me.displayName : null;
    out.role = state.me ? state.me.role : null;
    out.credit = state.me ? state.me.creditScore : null;

    // 1.5 清掉历史遗留的进行中预约，保证从干净状态开始
    const myNow = await api('GET', '/api/bookings/my?page=1&size=100');
    out.cleaned = 0;
    for (const b of myNow.items) {
      if (b.status === 'PENDING' || b.status === 'APPROVED' || b.status === 'CHECKED_IN') {
        try { await api('POST', '/api/bookings/' + b.id + '/cancel'); out.cleaned++; } catch (e) {}
      }
    }

    // 2. 选设备 + 切到明天
    state.selectedEquipmentId = 1;
    renderEquipments();
    const d = new Date(); d.setDate(d.getDate() + 1);
    state.date = isoDate(d);
    document.getElementById('datePicker').value = state.date;
    await loadSchedule();

    out.equipment = state.schedule.equipmentName;
    out.slots = state.schedule.slots.length;
    out.freeBefore = state.schedule.slots.filter(c => c.state === 'FREE').length;

    // 3. 点选一个连续两格空闲的区间
    const slots = state.schedule.slots;
    const i = slots.findIndex((c, k) => c.state === 'FREE' && slots[k + 1] && slots[k + 1].state === 'FREE');
    onCellClick(slots[i].start);
    onCellClick(slots[i + 1].start);
    out.selStart = state.selStart;
    out.selEnd = state.selEnd;
    out.rangeLabel = document.getElementById('chosenRange').textContent;

    // 4. 提交预约
    document.getElementById('purpose').value = tag;
    await submitBooking({ preventDefault: () => {} });
    out.toastAfterSubmit = document.getElementById('toast').textContent;
    out.myRows = document.querySelectorAll('#myList .booking').length;
    const badgeOf = (kw) => {
      const rows = Array.from(document.querySelectorAll('#myList .booking'));
      const row = rows.find((r) => r.textContent.indexOf(kw) >= 0);
      const b = row ? row.querySelector('.badge') : null;
      return b ? b.textContent.trim() : null;
    };
    out.firstBadge = badgeOf(tag);

    const my = await api('GET', '/api/bookings/my?page=1&size=20');
    const target = my.items.find(b => b.purpose === tag);
    out.bookingId = target ? target.id : null;
    out.statusCreated = target ? target.status : null;

    // 5. 管理员登录 -> 审批通过
    await doLogin('admin', 'admin123');
    out.adminRole = state.me ? state.me.role : null;
    await loadPending();
    out.pendingRows = state.pending.length;
    out.adminPanelVisible = document.getElementById('adminPanel').style.display !== 'none';
    if (state.pending.length) {
      await adminAction('approve', state.pending[0].id);
    }
    out.pendingAfter = document.querySelectorAll('#pendingList .booking').length;

    // 6. 学生登录 -> 状态变已通过 -> 签到（明天还没到时间，应报错）
    await doLogin('alice', '123456');
    await Promise.all([loadMyBookings(), loadSchedule(), loadStats()]);
    out.badgeAfterApprove = badgeOf(tag);

    await bookingAction('check-in', out.bookingId);
    out.checkInResult = document.getElementById('toast').textContent;

    // 7. 取消 -> 时段释放
    await bookingAction('cancel', out.bookingId);
    await loadSchedule();
    out.freeAfterCancel = state.schedule.slots.filter(c => c.state === 'FREE').length;
    out.badgeAfterCancel = badgeOf(tag);

    // 8. 统计条与日志
    out.statsBar = document.getElementById('statsBar').textContent.replace(/\\s+/g, ' ').trim();
    out.logLines = document.querySelectorAll('#logPanel div').length;
    out.equipmentCards = document.querySelectorAll('#equipmentList .eq').length;
    out.gridCells = document.querySelectorAll('#grid .cell').length;
    return out;
  })()`;

  const res = await send("Runtime.evaluate", {
    expression: script,
    awaitPromise: true,
    returnByValue: true,
  });

  if (res.exceptionDetails) {
    console.error("页面内异常:", JSON.stringify(res.exceptionDetails.exception || res.exceptionDetails));
    process.exit(1);
  }

  const out = res.result.value;
  let pass = 0;
  let fail = 0;
  const check = (name, cond, extra) => {
    if (cond) { pass++; console.log("  PASS  " + name); }
    else { fail++; console.log("  FAIL  " + name + (extra !== undefined ? "  >> " + extra : "")); }
  };

  console.log("\n=== 浏览器端到端 ===");
  check("登录成功且是学生", out.user === "林小艾" && out.role === "STUDENT", out.user + "/" + out.role);
  check("信用分 100", out.credit === 100, out.credit);
  check("设备卡片渲染 5 张", out.equipmentCards === 5, out.equipmentCards);
  check("排期 28 格", out.slots === 28, out.slots);
  check("初始 28 格空闲", out.freeBefore === 28, out.freeBefore);
  check("选中区间有文案", /–/.test(out.rangeLabel || ""), out.rangeLabel);
  check("提交后我的列表出现新行", out.myRows >= 1, out.myRows);
  check("状态是待审批", out.firstBadge === "待审批", out.firstBadge);
  check("接口侧状态 PENDING", out.statusCreated === "PENDING", out.statusCreated);
  check("切管理员后角色是 ADMIN", out.adminRole === "ADMIN", out.adminRole);
  check("管理员面板可见", out.adminPanelVisible === true, out.adminPanelVisible);
  check("待审批队列有 1 条", out.pendingRows === 1, out.pendingRows);
  check("审批后队列清空", out.pendingAfter === 0, out.pendingAfter);
  check("学生看到已通过", out.badgeAfterApprove === "已通过", out.badgeAfterApprove);
  check("未到时间签到被拒", /还没到|时间/.test(out.checkInResult || ""), out.checkInResult);
  check("提交无报错提示", /已提交|提交成功|待审批/.test(out.toastAfterSubmit || ""), out.toastAfterSubmit);
  check("取消后格位全释放", out.freeAfterCancel === 28, out.freeAfterCancel);
  check("取消后状态是已取消", out.badgeAfterCancel === "已取消", out.badgeAfterCancel);
  check("统计条渲染", /本周使用率/.test(out.statsBar || ""), out.statsBar);
  check("时间轴 28 个格子", out.gridCells === 28, out.gridCells);
  check("请求日志有记录", out.logLines > 5, out.logLines);

  console.log("\n统计条:", out.statsBar);
  console.log("签到拒绝提示:", out.checkInResult);
  console.log("请求日志行数:", out.logLines);

  const shot = await send("Page.captureScreenshot", { format: "png" });
  fs.mkdirSync(path.dirname(SHOT), { recursive: true });
  fs.writeFileSync(SHOT, Buffer.from(shot.data, "base64"));
  console.log("截图:", SHOT, fs.statSync(SHOT).size, "字节");

  console.log("\n=== 结果 ===");
  console.log("PASS=" + pass + "  FAIL=" + fail);
  ws.close();
  process.exit(fail === 0 ? 0 : 1);
}

main().catch((e) => {
  console.error("e2e 失败:", e);
  process.exit(1);
});
