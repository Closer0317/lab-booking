using System;
using System.Net;
using System.Text;

/// <summary>
/// 并发测试助手：在两个原生线程里同时打出两个 HTTP 请求，
/// 用来验证「唯一索引兜底」这条路径（exists 预查拦不住同时到达的两个请求）。
/// </summary>
public static class Par
{
    private static int Send(string url, string json, string token)
    {
        var req = (HttpWebRequest)WebRequest.Create(url);
        req.Method = "POST";
        req.ContentType = "application/json; charset=utf-8";
        req.Headers["Authorization"] = "Bearer " + token;
        req.Timeout = 20000;
        req.ReadWriteTimeout = 20000;

        var bytes = Encoding.UTF8.GetBytes(json);
        using (var s = req.GetRequestStream())
        {
            s.Write(bytes, 0, bytes.Length);
        }

        try
        {
            using (var r = (HttpWebResponse)req.GetResponse())
            {
                return (int)r.StatusCode;
            }
        }
        catch (WebException e)
        {
            if (e.Response == null)
            {
                return 0;
            }
            using (var r = (HttpWebResponse)e.Response)
            {
                return (int)r.StatusCode;
            }
        }
    }

    public static int[] PostBoth(string url, string bodyA, string bodyB, string token)
    {
        int a = 0;
        int b = 0;
        var t1 = new System.Threading.Thread(() => { a = Send(url, bodyA, token); });
        var t2 = new System.Threading.Thread(() => { b = Send(url, bodyB, token); });
        t1.Start();
        t2.Start();
        t1.Join();
        t2.Join();
        return new int[] { a, b };
    }
}
