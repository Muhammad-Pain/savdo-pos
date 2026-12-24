// «Ёвар»: пули байни кассаи Атлас (саҳифаи веб) ва дастгоҳҳои Windows.
//  • чек ва стикер — мустақим ба принтери интихобшуда (ду принтер дар як компютер), бе тиреза ва бе овезон шудан;
//  • қуттии пул — тавассути принтер;
//  • тарозу — ҳар COM-порт, бе пурсиши браузер.
// Танҳо дар худи компютер (127.0.0.1) гӯш мекунад ва танҳо ба сайти Атлас ҷавоб медиҳад.
using System;
using System.Collections.Generic;
using System.Drawing;
using System.Drawing.Drawing2D;
using System.Drawing.Printing;
using System.Globalization;
using System.IO;
using System.IO.Ports;
using System.Net;
using System.Net.Sockets;
using System.Runtime.InteropServices;
using System.Text;
using System.Threading;

namespace AtlasKassa
{
    internal sealed class Fail : Exception { public Fail(string code) : base(code) { } }

    internal sealed class Bridge
    {
        public const string Ver = "2.0";
        private static readonly int[] PortList = { 47611, 47612, 47613, 47614, 47615 };
        private readonly string _origin;
        private TcpListener _srv;
        public int Port;
        public DateTime LastSeen = DateTime.UtcNow;
        private readonly Dictionary<string, Ser> _ser = new Dictionary<string, Ser>(StringComparer.OrdinalIgnoreCase);
        private readonly Dictionary<string, object> _locks = new Dictionary<string, object>(StringComparer.OrdinalIgnoreCase);

        public Bridge(string origin) { _origin = origin.TrimEnd('/'); }

        public bool Start()
        {
            foreach (int p in PortList)
            {
                try { _srv = new TcpListener(IPAddress.Loopback, p); _srv.Start(32); Port = p; break; }
                catch (SocketException) { _srv = null; }
            }
            if (_srv == null) return false;
            var t = new Thread(Accept) { IsBackground = true, Name = "bridge" }; t.Start();
            var g = new Thread(Reaper) { IsBackground = true, Name = "reaper" }; g.Start();
            return true;
        }

        private void Accept()
        {
            while (true)
            {
                TcpClient c;
                try { c = _srv.AcceptTcpClient(); } catch { Thread.Sleep(200); continue; }
                ThreadPool.QueueUserWorkItem(_ => { try { using (c) Serve(c); } catch { /* саҳифа пайвастро канд */ } });
            }
        }

        // Саҳифа баста шуд — порти тарозу озод мешавад
        private void Reaper()
        {
            while (true)
            {
                Thread.Sleep(3000);
                lock (_ser)
                {
                    var dead = new List<string>();
                    foreach (var k in _ser) if ((DateTime.UtcNow - k.Value.Touched).TotalSeconds > 15) dead.Add(k.Key);
                    foreach (string k in dead) { _ser[k].Close(); _ser.Remove(k); }
                }
            }
        }

        // ───── HTTP ─────
        private void Serve(TcpClient c)
        {
            c.ReceiveTimeout = 15000; c.SendTimeout = 15000; c.NoDelay = true;
            NetworkStream s = c.GetStream();
            var head = new MemoryStream(); int st = 0;
            while (st < 4)
            {
                int b = s.ReadByte(); if (b < 0) return;
                head.WriteByte((byte)b); if (head.Length > 16384) return;
                st = (b == '\r' && (st == 0 || st == 2)) || (b == '\n' && (st == 1 || st == 3)) ? st + 1 : (b == '\r' ? 1 : 0);
            }
            string[] lines = Encoding.ASCII.GetString(head.ToArray()).Split(new[] { "\r\n" }, StringSplitOptions.None);
            string[] rq = lines[0].Split(' '); if (rq.Length < 2) return;
            var h = new Dictionary<string, string>(StringComparer.OrdinalIgnoreCase);
            for (int i = 1; i < lines.Length; i++) { int k = lines[i].IndexOf(':'); if (k > 0) h[lines[i].Substring(0, k).Trim()] = lines[i].Substring(k + 1).Trim(); }
            string origin = Get(h, "Origin"), host = Get(h, "Host");
            bool okHost = host == "127.0.0.1:" + Port || host == "localhost:" + Port;
            if (!okHost || !string.Equals(origin, _origin, StringComparison.OrdinalIgnoreCase)) { Send(s, 403, "application/json", Utf("{\"error\":\"FORBIDDEN\"}"), null); return; }
            LastSeen = DateTime.UtcNow;
            if (rq[0] == "OPTIONS") { Send(s, 204, null, new byte[0], origin); return; }
            int len; int.TryParse(Get(h, "Content-Length"), out len); if (len < 0 || len > 12 * 1024 * 1024) { Send(s, 413, "application/json", Utf("{\"error\":\"BIG\"}"), origin); return; }
            var body = new byte[len]; int got = 0; while (got < len) { int n = s.Read(body, got, len - got); if (n <= 0) return; got += n; }
            string path = rq[1], qs = ""; int q = path.IndexOf('?'); if (q >= 0) { qs = path.Substring(q + 1); path = path.Substring(0, q); }
            var a = new Dictionary<string, string>(StringComparer.OrdinalIgnoreCase);
            foreach (string p in qs.Split('&')) { int k = p.IndexOf('='); if (k > 0) a[p.Substring(0, k)] = Uri.UnescapeDataString(p.Substring(k + 1).Replace('+', ' ')); }
            try
            {
                bool bin; byte[] r = Route(rq[0], path, a, body, out bin);
                Send(s, 200, bin ? "application/octet-stream" : "application/json", r, origin);
            }
            catch (Fail e) { Send(s, 400, "application/json", Utf("{\"error\":" + J(e.Message) + "}"), origin); }
            catch (Exception e) { Send(s, 500, "application/json", Utf("{\"error\":\"ERROR\",\"message\":" + J(e.Message) + "}"), origin); }
        }

        private static void Send(NetworkStream s, int code, string type, byte[] body, string origin)
        {
            var b = new StringBuilder("HTTP/1.1 " + code + " " + (code < 300 ? "OK" : "Error") + "\r\n");
            if (origin != null)
                b.Append("Access-Control-Allow-Origin: " + origin + "\r\nVary: Origin\r\nAccess-Control-Allow-Methods: GET, POST, OPTIONS\r\nAccess-Control-Allow-Headers: Content-Type\r\n" +
                         "Access-Control-Allow-Private-Network: true\r\nAccess-Control-Allow-Local-Network: true\r\nAccess-Control-Max-Age: 7200\r\n");
            if (type != null) b.Append("Content-Type: " + type + "\r\n");
            b.Append("Cache-Control: no-store\r\nX-Content-Type-Options: nosniff\r\nContent-Length: " + body.Length + "\r\nConnection: close\r\n\r\n");
            byte[] hb = Encoding.ASCII.GetBytes(b.ToString()); s.Write(hb, 0, hb.Length); if (body.Length > 0) s.Write(body, 0, body.Length); s.Flush();
        }

        private byte[] Route(string m, string path, Dictionary<string, string> a, byte[] body, out bool bin)
        {
            bin = false;
            switch (path)
            {
                case "/v1/info": return Utf(Info());
                case "/v1/status": return Utf(Printers.Json(Need(a, "printer")));
                case "/v1/raw": Post(m); Work(Need(a, "printer"), () => Printers.Raw(Need(a, "printer"), body)); return Ok;
                case "/v1/image":
                    Post(m);
                    Work(Need(a, "printer"), () => Printers.Image(Need(a, "printer"), body, Num(a, "pw", 58), Num(a, "ph", 40), Num(a, "w", 58), Num(a, "h", 40), (int)Num(a, "copies", 1)));
                    return Ok;
                case "/v1/purge": Post(m); Printers.Purge(Need(a, "printer")); return Ok;
                case "/v1/serial/open": Post(m); Open(Need(a, "port"), (int)Num(a, "baud", 9600)); return Ok;
                case "/v1/serial/read": bin = true; return Port1(a).Read((int)Num(a, "wait", 500));
                case "/v1/serial/write": Post(m); Port1(a).Write(body); return Ok;
                case "/v1/serial/close": Post(m); lock (_ser) { Ser x; if (_ser.TryGetValue(Need(a, "port"), out x)) { x.Close(); _ser.Remove(Need(a, "port")); } } return Ok;
            }
            throw new Fail("NOT_FOUND");
        }
        private static readonly byte[] Ok = Encoding.ASCII.GetBytes("{\"ok\":true}");
        private static void Post(string m) { if (m != "POST") throw new Fail("METHOD"); }
        private static byte[] Utf(string s) { return new UTF8Encoding(false).GetBytes(s); }
        private static string Get(Dictionary<string, string> d, string k) { string v; return d.TryGetValue(k, out v) ? v : ""; }
        private static string Need(Dictionary<string, string> d, string k) { string v = Get(d, k); if (v.Length == 0 || v.Length > 260) throw new Fail("BAD_REQUEST"); return v; }
        private static double Num(Dictionary<string, string> d, string k, double def) { double v; return double.TryParse(Get(d, k), NumberStyles.Float, CultureInfo.InvariantCulture, out v) ? v : def; }
        public static string J(string s)
        {
            var b = new StringBuilder("\"");
            foreach (char c in s ?? "") { if (c == '"' || c == '\\') b.Append('\\').Append(c); else if (c < 32) b.Append("\\u" + ((int)c).ToString("x4")); else b.Append(c); }
            return b.Append('"').ToString();
        }

        private string Info()
        {
            var pr = new List<string>(); try { foreach (string n in Printers.List()) pr.Add(Printers.Json(n)); } catch { /* хидмати чоп хомӯш */ }
            var pt = new List<string>(); try { var names = new List<string>(SerialPort.GetPortNames()); names.Sort((x, y) => x.Length != y.Length ? x.Length - y.Length : string.CompareOrdinal(x, y)); foreach (string n in names) if (!pt.Contains(J(n))) pt.Add(J(n)); } catch { /* порт нест */ }
            return "{\"ver\":" + J(Ver) + ",\"os\":" + J(Environment.OSVersion.VersionString) + ",\"pc\":" + J(Environment.MachineName) + ",\"printers\":[" + string.Join(",", pr.ToArray()) + "],\"ports\":[" + string.Join(",", pt.ToArray()) + "]}";
        }

        // Чоп дар ришта-и алоҳида: драйвери овезон кассаро намебандад
        private void Work(string printer, Action job)
        {
            object l; lock (_locks) { if (!_locks.TryGetValue(printer, out l)) _locks[printer] = l = new object(); }
            Exception err = null; bool done = false;
            var t = new Thread(() =>
            {
                if (!Monitor.TryEnter(l, 10000)) { err = new Fail("BUSY"); done = true; return; }
                try { job(); } catch (Exception e) { err = e; } finally { Monitor.Exit(l); done = true; }
            }) { IsBackground = true };
            t.SetApartmentState(ApartmentState.STA); t.Start(); t.Join(14000);
            if (!done) throw new Fail("TIMEOUT");
            if (err != null) { if (err is Fail) throw err; throw new Fail(err is InvalidPrinterException ? "NO_PRINTER" : "PRINT_FAILED: " + err.Message); }
        }

        // ───── COM-порт ─────
        private void Open(string port, int baud)
        {
            lock (_ser)
            {
                Ser x; if (_ser.TryGetValue(port, out x)) { if (x.Baud == baud && x.Alive) { x.Touched = DateTime.UtcNow; return; } x.Close(); _ser.Remove(port); }
                _ser[port] = new Ser(port, baud);
            }
        }
        private Ser Port1(Dictionary<string, string> a) { lock (_ser) { Ser x; if (!_ser.TryGetValue(Need(a, "port"), out x) || !x.Alive) throw new Fail("CLOSED"); x.Touched = DateTime.UtcNow; return x; } }

        private sealed class Ser
        {
            public readonly int Baud; public volatile bool Alive = true; public DateTime Touched = DateTime.UtcNow;
            private readonly SerialPort _p; private readonly MemoryStream _buf = new MemoryStream();
            public Ser(string port, int baud)
            {
                Baud = baud; _p = new SerialPort(port, baud, Parity.None, 8, StopBits.One) { ReadTimeout = 250, WriteTimeout = 1500 };
                try { _p.Open(); }
                catch (UnauthorizedAccessException) { throw new Fail("PORT_BUSY"); }
                catch (Exception) { throw new Fail("NO_PORT"); }
                try { _p.DtrEnable = true; _p.RtsEnable = true; } catch { /* порти виртуалӣ */ }
                new Thread(Loop) { IsBackground = true, Name = "com" }.Start();
            }
            private void Loop()
            {
                var b = new byte[2048];
                while (Alive)
                {
                    int n;
                    try { n = _p.Read(b, 0, b.Length); } catch (TimeoutException) { continue; } catch { break; }
                    if (n <= 0) { Thread.Sleep(20); continue; }
                    lock (_buf) { if (_buf.Length > 65536) _buf.SetLength(0); _buf.Position = _buf.Length; _buf.Write(b, 0, n); Monitor.PulseAll(_buf); }
                }
                Alive = false; lock (_buf) Monitor.PulseAll(_buf);
            }
            public byte[] Read(int wait)
            {
                lock (_buf)
                {
                    if (_buf.Length == 0 && Alive) Monitor.Wait(_buf, Math.Max(0, Math.Min(5000, wait)));
                    byte[] r = _buf.ToArray(); _buf.SetLength(0); Touched = DateTime.UtcNow; return r;
                }
            }
            public void Write(byte[] d) { try { _p.Write(d, 0, d.Length); } catch (TimeoutException) { throw new Fail("TIMEOUT"); } catch { Alive = false; throw new Fail("CLOSED"); } }
            public void Close() { Alive = false; try { _p.Close(); } catch { /* */ } }
        }
    }

    // ───── Принтерҳои Windows ─────
    internal static class Printers
    {
        [StructLayout(LayoutKind.Sequential, CharSet = CharSet.Unicode)] private struct DOC_INFO_1 { public string pDocName; public string pOutputFile; public string pDatatype; }
        [StructLayout(LayoutKind.Sequential, CharSet = CharSet.Unicode)]
        private struct PRINTER_INFO_2
        {
            public string pServerName, pPrinterName, pShareName, pPortName, pDriverName, pComment, pLocation; public IntPtr pDevMode; public string pSepFile, pPrintProcessor, pDatatype, pParameters; public IntPtr pSecurityDescriptor;
            public uint Attributes, Priority, DefaultPriority, StartTime, UntilTime, Status, cJobs, AveragePPM;
        }
        [StructLayout(LayoutKind.Sequential, CharSet = CharSet.Unicode)] private struct PRINTER_DEFAULTS { public string pDatatype; public IntPtr pDevMode; public int DesiredAccess; }
        [DllImport("winspool.drv", CharSet = CharSet.Unicode, SetLastError = true)] private static extern bool OpenPrinterW(string n, out IntPtr h, IntPtr d);
        [DllImport("winspool.drv", CharSet = CharSet.Unicode, SetLastError = true, EntryPoint = "OpenPrinterW")] private static extern bool OpenPrinterEx(string n, out IntPtr h, ref PRINTER_DEFAULTS d);
        [DllImport("winspool.drv", SetLastError = true)] private static extern bool ClosePrinter(IntPtr h);
        [DllImport("winspool.drv", CharSet = CharSet.Unicode, SetLastError = true)] private static extern int StartDocPrinterW(IntPtr h, int level, ref DOC_INFO_1 d);
        [DllImport("winspool.drv", SetLastError = true)] private static extern bool EndDocPrinter(IntPtr h);
        [DllImport("winspool.drv", SetLastError = true)] private static extern bool StartPagePrinter(IntPtr h);
        [DllImport("winspool.drv", SetLastError = true)] private static extern bool EndPagePrinter(IntPtr h);
        [DllImport("winspool.drv", SetLastError = true)] private static extern bool WritePrinter(IntPtr h, byte[] b, int n, out int w);
        [DllImport("winspool.drv", CharSet = CharSet.Unicode, SetLastError = true)] private static extern bool GetPrinterW(IntPtr h, int level, IntPtr b, int n, out int need);
        [DllImport("winspool.drv", CharSet = CharSet.Unicode, SetLastError = true)] private static extern bool GetPrinterDriverW(IntPtr h, string env, int level, IntPtr b, int n, out int need);
        [DllImport("winspool.drv", CharSet = CharSet.Unicode, SetLastError = true)] private static extern bool SetPrinterW(IntPtr h, int level, IntPtr b, int cmd);

        public static List<string> List() { var r = new List<string>(); foreach (string n in PrinterSettings.InstalledPrinters) r.Add(n); return r; }
        private static bool Has(string name) { foreach (string n in PrinterSettings.InstalledPrinters) if (string.Equals(n, name, StringComparison.OrdinalIgnoreCase)) return true; return false; }

        public static string Json(string name)
        {
            string port = "", drv = ""; uint st = 0, jobs = 0, attr = 0; IntPtr h;
            if (OpenPrinterW(name, out h, IntPtr.Zero))
            {
                try
                {
                    int need; GetPrinterW(h, 2, IntPtr.Zero, 0, out need);
                    if (need > 0)
                    {
                        IntPtr m = Marshal.AllocHGlobal(need);
                        try { if (GetPrinterW(h, 2, m, need, out need)) { var i = (PRINTER_INFO_2)Marshal.PtrToStructure(m, typeof(PRINTER_INFO_2)); port = i.pPortName; drv = i.pDriverName; st = i.Status; jobs = i.cJobs; attr = i.Attributes; } }
                        finally { Marshal.FreeHGlobal(m); }
                    }
                }
                finally { ClosePrinter(h); }
            }
            bool def = false; try { def = string.Equals(new PrinterSettings().PrinterName, name, StringComparison.OrdinalIgnoreCase); } catch { /* */ }
            // PAUSED 1 · ERROR 2 · PAPER_JAM 8 · PAPER_OUT 16 · OFFLINE 128 · DOOR_OPEN 4194304 · WORK_OFFLINE (attr 0x400)
            string bad = (st & 16) != 0 ? "paper" : (st & 8) != 0 ? "jam" : (st & 0x400000) != 0 ? "door" : (st & 128) != 0 || (attr & 0x400) != 0 ? "offline" : (st & 1) != 0 ? "paused" : (st & 2) != 0 ? "error" : "";
            return "{\"name\":" + Bridge.J(name) + ",\"port\":" + Bridge.J(port) + ",\"driver\":" + Bridge.J(drv) + ",\"def\":" + (def ? "true" : "false") + ",\"jobs\":" + jobs + ",\"bad\":" + Bridge.J(bad) + "}";
        }

        private static Exception Err(string what) { return new Fail(what + "_" + Marshal.GetLastWin32Error()); }

        // Байтҳои ESC/POS ё TSPL бевосита ба принтер
        public static void Raw(string name, byte[] data)
        {
            if (!Has(name)) throw new Fail("NO_PRINTER");
            IntPtr h; if (!OpenPrinterW(name, out h, IntPtr.Zero)) throw Err("OPEN");
            try
            {
                var d = new DOC_INFO_1 { pDocName = "Atlas", pOutputFile = null, pDatatype = V4(h) ? "XPS_PASS" : "RAW" };
                if (StartDocPrinterW(h, 1, ref d) == 0) throw Err("DOC");
                bool ok = false;
                try
                {
                    if (!StartPagePrinter(h)) throw Err("PAGE");
                    int at = 0; while (at < data.Length) { int n = Math.Min(16384, data.Length - at), w; var part = new byte[n]; Buffer.BlockCopy(data, at, part, 0, n); if (!WritePrinter(h, part, n, out w) || w <= 0) throw Err("WRITE"); at += w; }
                    EndPagePrinter(h); ok = true;
                }
                finally { if (!EndDocPrinter(h) && ok) throw Err("END"); }
            }
            finally { ClosePrinter(h); }
        }
        // Драйверҳои насли 4 (XPS) маълумоти хомро танҳо бо навъи XPS_PASS мегиранд
        private static bool V4(IntPtr h)
        {
            int need; GetPrinterDriverW(h, null, 2, IntPtr.Zero, 0, out need); if (need <= 0) return false;
            IntPtr m = Marshal.AllocHGlobal(need); try { return GetPrinterDriverW(h, null, 2, m, need, out need) && Marshal.ReadInt32(m) >= 4; } finally { Marshal.FreeHGlobal(m); }
        }

        // Андозаи худи драйвер (масалан «40x30 mm»), агар бошад; вагарна — андозаи худӣ
        private static PaperSize Paper(PrinterSettings ps, int w, int h)
        {
            try { foreach (PaperSize x in ps.PaperSizes) if (Math.Abs(x.Width - w) <= 6 && Math.Abs(x.Height - h) <= 6) return x; } catch { /* драйвер рӯйхат надод */ }
            return new PaperSize("Atlas " + w + "x" + h, w, h) { RawKind = 256 };
        }

        // Сурат тавассути драйвер (ба ҳар принтер мувофиқ): андозаҳо бо мм
        public static void Image(string name, byte[] png, double pw, double ph, double w, double h, int copies)
        {
            if (!Has(name)) throw new Fail("NO_PRINTER"); if (pw < 10 || ph < 5 || pw > 400 || ph > 3000) throw new Fail("BAD_REQUEST");
            using (var ms = new MemoryStream(png)) using (var img = System.Drawing.Image.FromStream(ms)) using (var doc = new PrintDocument())
            {
                doc.DocumentName = "Atlas"; doc.PrinterSettings.PrinterName = name; doc.PrintController = new StandardPrintController(); doc.OriginAtMargins = false;
                doc.DefaultPageSettings.Margins = new Margins(0, 0, 0, 0); doc.DefaultPageSettings.Landscape = false;
                PaperSize paper = Paper(doc.PrinterSettings, (int)Math.Round(pw / 25.4 * 100), (int)Math.Round(ph / 25.4 * 100));
                doc.PrinterSettings.DefaultPageSettings.PaperSize = paper; doc.DefaultPageSettings.PaperSize = paper;
                doc.QueryPageSettings += (o, e) => { e.PageSettings.PaperSize = paper; e.PageSettings.Landscape = false; };
                int left = Math.Max(1, Math.Min(500, copies));
                doc.PrintPage += (o, e) =>
                {
                    e.Graphics.PageUnit = GraphicsUnit.Millimeter; e.Graphics.InterpolationMode = InterpolationMode.NearestNeighbor; e.Graphics.PixelOffsetMode = PixelOffsetMode.Half;
                    e.Graphics.DrawImage(img, new RectangleF(0, 0, (float)w, (float)h)); e.HasMorePages = --left > 0;
                };
                doc.Print();
            }
        }

        public static void Purge(string name)
        {
            IntPtr h; var d = new PRINTER_DEFAULTS { DesiredAccess = 0x000F000C }; // PRINTER_ALL_ACCESS
            if (!OpenPrinterEx(name, out h, ref d)) throw new Fail("NO_RIGHTS");
            try { if (!SetPrinterW(h, 0, IntPtr.Zero, 3)) throw new Fail("NO_RIGHTS"); } finally { ClosePrinter(h); }
        }
    }
}
