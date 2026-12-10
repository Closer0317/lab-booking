package com.example.lab;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * 接口层回归：用 MockMvc 走真实的拦截器 + 参数绑定 + 全局异常处理，
 * 不启动 8081 端口，所以可以和单元测试一起放在 mvn test 里跑。
 */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:labtest;DB_CLOSE_DELAY=-1",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "lab.no-show-sweep-cron=0 0 0 1 1 *"
})
@AutoConfigureMockMvc
class BookingApiTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper json;

    private final LocalDate day = LocalDate.now().plusDays(1);

    private String login(String username, String password) throws Exception {
        MvcResult res = mvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .characterEncoding("UTF-8")
                        .content("{\"username\":\"" + username + "\",\"password\":\"" + password + "\"}"))
                .andReturn();
        JsonNode body = json.readTree(res.getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8));
        assertEquals(0, body.path("code").asInt());
        String token = body.path("data").path("token").asText();
        assertNotNull(token);
        return token;
    }

    private JsonNode callPost(String path, Map<String, Object> body, String token) throws Exception {
        String content = body == null ? "" : json.writeValueAsString(body);
        MvcResult res = mvc.perform(post(path)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .characterEncoding("UTF-8")
                        .content(content))
                .andReturn();
        return json.readTree(res.getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8));
    }

    private Map<String, Object> booking(long equipmentId, LocalDateTime start, LocalDateTime end, String purpose) {
        Map<String, Object> m = new HashMap<>();
        m.put("equipmentId", equipmentId);
        m.put("start", start.toString());
        m.put("end", end.toString());
        m.put("purpose", purpose);
        return m;
    }

    @Test
    @DisplayName("未登录访问业务接口被拦：401")
    void unauthorized() throws Exception {
        MvcResult res = mvc.perform(get("/api/equipments")).andReturn();
        assertEquals(401, res.getResponse().getStatus());
    }

    @Test
    @DisplayName("错误密码 401，正确密码拿到 token")
    void loginFlow() throws Exception {
        MvcResult bad = mvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .characterEncoding("UTF-8")
                        .content("{\"username\":\"alice\",\"password\":\"nope\"}"))
                .andReturn();
        assertEquals(401, bad.getResponse().getStatus());

        String token = login("alice", "123456");
        JsonNode me = json.readTree(mvc.perform(get("/api/auth/me")
                        .header("Authorization", "Bearer " + token))
                .andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8));
        assertEquals("alice", me.path("data").path("username").asText());
    }

    @Test
    @DisplayName("设备列表带中文，一台需要审批、一台不需要")
    void equipmentList() throws Exception {
        String token = login("alice", "123456");
        JsonNode body = json.readTree(mvc.perform(get("/api/equipments")
                        .header("Authorization", "Bearer " + token))
                .andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8));
        JsonNode items = body.path("data");
        assertEquals(5, items.size());
        boolean hasApproval = false;
        boolean hasDirect = false;
        for (JsonNode e : items) {
            if (e.path("requiresApproval").asBoolean()) {
                hasApproval = true;
                assertTrue(e.path("statusText").asText().length() > 0);
            } else {
                hasDirect = true;
            }
        }
        assertTrue(hasApproval && hasDirect);
    }

    @Test
    @DisplayName("排期返回 28 格，初始全空闲")
    void schedule() throws Exception {
        String token = login("alice", "123456");
        JsonNode body = json.readTree(mvc.perform(get("/api/bookings/schedule")
                        .param("equipmentId", "3")
                        .param("date", day.toString())
                        .header("Authorization", "Bearer " + token))
                .andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8));
        JsonNode slots = body.path("data").path("slots");
        assertEquals(28, slots.size());
        for (JsonNode s : slots) {
            assertEquals("FREE", s.path("state").asText());
        }
        assertTrue(body.path("data").path("slotMinutes").asInt() == 30);
    }

    @Test
    @DisplayName("需审批设备提交后是待审批")
    void pendingBooking() throws Exception {
        String token = login("alice", "123456");
        Map<String, Object> req = booking(1L, day.atTime(9, 0), day.atTime(10, 0), "细胞荧光成像");
        JsonNode body = callPost("/api/bookings", req, token);
        assertEquals(0, body.path("code").asInt());
        assertEquals("PENDING", body.path("data").path("status").asText());
        assertEquals("待审批", body.path("data").path("statusText").asText());
        assertEquals("细胞荧光成像", body.path("data").path("purpose").asText());
    }

    @Test
    @DisplayName("同时段被别人抢走返回 409")
    void conflict() throws Exception {
        String alice = login("alice", "123456");
        String bob = login("bob", "123456");
        callPost("/api/bookings", booking(1L, day.atTime(11, 0), day.atTime(12, 0), "占位"), alice);
        JsonNode body = callPost("/api/bookings", booking(1L, day.atTime(11, 30), day.atTime(12, 30), "抢"), bob);
        assertEquals(409, body.path("code").asInt());
        assertTrue(body.path("message").asText().length() > 0);
    }

    @Test
    @DisplayName("同一个人同一时间只能约一台设备")
    void oneEquipmentPerUser() throws Exception {
        String alice = login("alice", "123456");
        callPost("/api/bookings", booking(1L, day.atTime(13, 0), day.atTime(14, 0), "第一台"), alice);
        JsonNode body = callPost("/api/bookings", booking(2L, day.atTime(13, 0), day.atTime(14, 0), "第二台"), alice);
        assertEquals(409, body.path("code").asInt());
        assertTrue(body.path("message").asText().contains("同一时间"));
    }

    @Test
    @DisplayName("未对齐 / 反向 / 超时长 都被 400 拒绝")
    void badRequests() throws Exception {
        String token = login("alice", "123456");
        assertEquals(400, callPost("/api/bookings", booking(3L, day.atTime(15, 10), day.atTime(16, 0), "未对齐"), token)
                .path("code").asInt());
        assertEquals(400, callPost("/api/bookings", booking(3L, day.atTime(16, 0), day.atTime(15, 0), "反向"), token)
                .path("code").asInt());
        assertEquals(400, callPost("/api/bookings", booking(3L, day.atTime(16, 0), day.atTime(20, 30), "超长"), token)
                .path("code").asInt());
    }

    @Test
    @DisplayName("学生调管理员接口 403")
    void forbidden() throws Exception {
        String token = login("alice", "123456");
        JsonNode body = callPost("/api/admin/bookings/1/approve", null, token);
        assertEquals(403, body.path("code").asInt());
    }

    @Test
    @DisplayName("待审批不能签到")
    void cannotCheckInPending() throws Exception {
        String token = login("alice", "123456");
        JsonNode created = callPost("/api/bookings", booking(1L, day.atTime(17, 0), day.atTime(18, 0), "待审批"), token);
        long id = created.path("data").path("id").asLong();
        JsonNode body = callPost("/api/bookings/" + id + "/check-in", null, token);
        assertEquals(409, body.path("code").asInt());
    }

    @Test
    @DisplayName("统计接口字段齐全")
    void stats() throws Exception {
        String token = login("alice", "123456");
        JsonNode body = json.readTree(mvc.perform(get("/api/stats")
                        .header("Authorization", "Bearer " + token))
                .andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8));
        JsonNode d = body.path("data");
        assertEquals(5, d.path("equipmentCount").asInt());
        assertEquals(980, d.path("weekCapacitySlots").asInt());
        assertTrue(d.path("utilizationPercent").asDouble() >= 0);
        assertTrue(d.path("averageCredit").asDouble() > 0);
    }

    @Test
    @DisplayName("坏 JSON 400 而不是 500")
    void badJson() throws Exception {
        String token = login("alice", "123456");
        MvcResult res = mvc.perform(post("/api/bookings")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .characterEncoding("UTF-8")
                        .content("{\"equipmentId\": "))
                .andReturn();
        assertEquals(400, res.getResponse().getStatus());
    }

    @Test
    @DisplayName("不存在的路径 404")
    void notFound() throws Exception {
        String token = login("alice", "123456");
        MvcResult res = mvc.perform(get("/api/nope").header("Authorization", "Bearer " + token)).andReturn();
        assertEquals(404, res.getResponse().getStatus());
    }
}