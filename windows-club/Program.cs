// «Атлас Клуб» — қулфи компютери мизоҷ барои клуби компютерӣ.
//  • то пардохт экран баста аст: ном, нарх ва QR; мизоҷ скан мекунад, вақт мегирад ва пардохт мекунад;
//  • касса (ё бонк) пулро тасдиқ кард — экран худаш кушода мешавад, вақт дар гӯша менамояд;
//  • 5 ва 1 дақиқа пеш огоҳ мекунад, вақт тамом шуд — экран худаш баста мешавад;
//  • бе интернет: вақти гирифташуда то охир кор мекунад, вақти нав танҳо бо рамзи соҳибкор.
// Соати компютерро иваз кардан вақтро зиёд намекунад: вақт аз сервер ва Stopwatch гирифта мешавад.
using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.Drawing;
using System.Drawing.Drawing2D;
using System.Drawing.Text;
using System.Globalization;
using System.IO;
using System.Net;
using System.Reflection;
using System.Runtime.InteropServices;
using System.Security.Cryptography;
using System.Text;
using System.Threading;
using System.Web.Script.Serialization;
using System.Windows.Forms;
using Timer = System.Windows.Forms.Timer;

namespace AtlasClub
{
    internal static class Cfg
    {
        public const string Site = "https://atlas-kassa.vercel.app";
        public static string Api = "https://etekwzujmwnvawlamyip.supabase.co";
        public const string Key = "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJpc3MiOiJzdXBhYmFzZSIsInJlZiI6ImV0ZWt3enVqbXdudmF3bGFteWlwIiwicm9sZSI6ImFub24iLCJpYXQiOjE3OTQ1Nzg5NDQsImV4cCI6MjExMDE1NDk0NH0.bck1xwHLQYeBJs9YqWAhSUQ3KjtUVsw-OmyYUn4UUeU";
        public static string Dir { get { return Path.GetDirectoryName(Assembly.GetExecutingAssembly().Location) ?? "."; } }
        private static string IniPath { get { return Path.Combine(Dir, "club.ini"); } }

        public static Dictionary<string, string> Read()
        {
            var d = new Dictionary<string, string>(StringComparer.OrdinalIgnoreCase);
            try
            {
                if (File.Exists(IniPath))
                    foreach (string raw in File.ReadAllLines(IniPath, Encoding.UTF8))
                    {
                        int i = raw.IndexOf('=');
                        if (i > 0 && raw[0] != ';' && raw[0] != '#') d[raw.Substring(0, i).Trim()] = raw.Substring(i + 1).Trim();
                    }
            }
            catch { }
            return d;
        }
        public static void Write(string k, string v)
        {
            Dictionary<string, string> d = Read(); d[k] = v;
            var sb = new StringBuilder();
            foreach (KeyValuePair<string, string> x in d) sb.Append(x.Key).Append('=').Append(x.Value).Append("\r\n");
            File.WriteAllText(IniPath, sb.ToString(), Encoding.UTF8);
        }
        private static string Hash(string pass, byte[] salt)
        {
            using (var h = new Rfc2898DeriveBytes(pass, salt, 20000)) return Convert.ToBase64String(h.GetBytes(32));
        }
        public static void SetPass(string pass)
        {
            var salt = new byte[16]; using (var r = new RNGCryptoServiceProvider()) r.GetBytes(salt);
            Write("pass", Convert.ToBase64String(salt) + ":" + Hash(pass, salt));
        }
        public static bool HasPass { get { string v; return Read().TryGetValue("pass", out v) && v.IndexOf(':') > 0; } }
        public static bool CheckPass(string pass)
        {
            string v; if (!Read().TryGetValue("pass", out v)) return true;
            int i = v.IndexOf(':'); if (i < 1) return true;
            string a = v.Substring(i + 1), b = Hash(pass, Convert.FromBase64String(v.Substring(0, i))); int diff = a.Length ^ b.Length;
            for (int j = 0; j < a.Length && j < b.Length; j++) diff |= a[j] ^ b[j];
            return diff == 0;
        }
        // калиди ин компютер: дар ProgramData, барои ҳамаи корбарони Windows якто
        public static string ScreenKey()
        {
            string dir = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.CommonApplicationData), "AtlasClub"), f = Path.Combine(dir, "screen.key");
            try { if (File.Exists(f)) { string k = File.ReadAllText(f).Trim(); if (k.Length >= 24) return k; } } catch { }
            var b = new byte[24]; using (var r = new RNGCryptoServiceProvider()) r.GetBytes(b);
            var sb = new StringBuilder(); foreach (byte x in b) sb.Append(x.ToString("x2"));
            try { Directory.CreateDirectory(dir); File.WriteAllText(f, sb.ToString()); } catch { }
            return sb.ToString();
        }
    }

    // ҳолати экран аз сервер
    internal sealed class State
    {
        public bool Paired, Open, Off, Service, Self, Timed, Paused, HasSession;
        public string Pin = "", Shop = "", Name = "", Code = "", Note = "";
        public long SessionId; public double Acc, Amount; public DateTime Now, Ends, RunFrom;
        public List<KeyValuePair<string, string>> Packs = new List<KeyValuePair<string, string>>();
        private readonly Stopwatch age = Stopwatch.StartNew();

        private static Dictionary<string, object> Obj(Dictionary<string, object> d, string k) { object v; return d != null && d.TryGetValue(k, out v) ? v as Dictionary<string, object> : null; }
        private static string Str(Dictionary<string, object> d, string k) { object v; return d != null && d.TryGetValue(k, out v) && v != null ? Convert.ToString(v, CultureInfo.InvariantCulture) : ""; }
        private static bool Bool(Dictionary<string, object> d, string k) { return Str(d, k).ToLowerInvariant() == "true"; }
        private static double Num(Dictionary<string, object> d, string k) { double v; return double.TryParse(Str(d, k), NumberStyles.Any, CultureInfo.InvariantCulture, out v) ? v : 0; }
        private static DateTime Time(Dictionary<string, object> d, string k)
        {
            DateTimeOffset v; return DateTimeOffset.TryParse(Str(d, k), CultureInfo.InvariantCulture, DateTimeStyles.AssumeUniversal, out v) ? v.UtcDateTime : DateTime.MinValue;
        }
        public static string Money(double v) { return Math.Round(v, 2).ToString("0.##", CultureInfo.InvariantCulture).Replace('.', ',') + " с."; }
        public static string Dur(int m) { int h = m / 60, r = m % 60; return h > 0 ? h + " соат" + (r > 0 ? " " + r + " дақ" : "") : r + " дақ"; }
        public static string Clock(double sec) { int s = Math.Max(0, (int)Math.Floor(sec)); return s / 3600 + ":" + (s / 60 % 60).ToString("00") + ":" + (s % 60).ToString("00"); }
        public static string Hm(DateTime utc) { return utc.AddHours(5).ToString("HH:mm", CultureInfo.InvariantCulture); }

        public static State Parse(string json)
        {
            var d = new JavaScriptSerializer().DeserializeObject(json) as Dictionary<string, object>; if (d == null) throw new Exception("json");
            var s = new State { Paired = Bool(d, "paired"), Open = Bool(d, "open"), Off = Bool(d, "off"), Service = Bool(d, "service"), Pin = Str(d, "pin"), Now = Time(d, "now") };
            Dictionary<string, object> st = Obj(d, "station"), o = Obj(d, "opts"), ss = Obj(d, "session"), p = Obj(d, "pending"), b = Obj(d, "booking");
            s.Shop = Str(Obj(d, "shop"), "name"); s.Name = Str(st, "name"); s.Code = Str(st, "code"); s.Self = Bool(o, "self");
            if (ss != null)
            {
                s.HasSession = true; s.SessionId = (long)Num(ss, "id"); s.Timed = Str(ss, "mode") == "timed"; s.Paused = Str(ss, "status") == "paused";
                s.Ends = Time(ss, "ends_at"); s.RunFrom = Time(ss, "run_from"); s.Acc = Num(ss, "acc_sec"); s.Amount = Num(ss, "amount");
            }
            object pk; object[] arr = d.TryGetValue("packs", out pk) ? pk as object[] : null;
            if (arr != null) foreach (object x in arr) { var q = x as Dictionary<string, object>; if (q != null && s.Packs.Count < 5) s.Packs.Add(new KeyValuePair<string, string>(Str(q, "name"), Money(Num(q, "price")))); }
            if (s.Packs.Count == 0 && st != null) s.Packs.Add(new KeyValuePair<string, string>("1 соат", Money(Hour(st, o, s.Now))));
            if (p != null) s.Note = Str(p, "method") == "cash" ? "Ба касса " + Money(Num(p, "amount")) + " диҳед — " + Dur((int)Num(p, "minutes")) : "Пардохт санҷида мешавад…";
            else if (b != null) s.Note = "Брон: " + Str(b, "name") + ", соати " + Hm(Time(b, "start_at"));
            return s;
        }
        // нархи як соати оянда бо назардошти нархи шабона
        private static double Hour(Dictionary<string, object> st, Dictionary<string, object> o, DateTime now)
        {
            double r = Num(st, "rate"), e = Str(st, "rate_eve") == "" ? r : Num(st, "rate_eve"), sum = 0, step = Math.Max(Num(o, "money"), 0.01);
            Func<string, int> m = delegate (string v) { int i = v.IndexOf(':'); int h, n; return i > 0 && int.TryParse(v.Substring(0, i), out h) && int.TryParse(v.Substring(i + 1, 2), out n) ? h * 60 + n : 0; };
            int a = m(Str(o, "eve_from")), z = m(Str(o, "eve_to"));
            for (int i = 0; i < 60; i++) { DateTime t = now.AddHours(5).AddMinutes(i); int x = t.Hour * 60 + t.Minute; sum += (a <= z ? x >= a && x < z : x >= a || x < z) ? e : r; }
            return Math.Round(sum / 60 / step) * step;
        }
        public DateTime ServerNow { get { return Now + age.Elapsed; } }
        public double Left { get { return Timed ? Math.Max(0, (Ends - ServerNow).TotalSeconds) : -1; } }
        public double Spent { get { return Acc + (RunFrom > DateTime.MinValue ? Math.Max(0, (ServerNow - RunFrom).TotalSeconds) : 0); } }
        public bool IsOpen { get { return Paired && Open && (Service || !(HasSession && Timed && Left <= 0)); } }
        public double Age { get { return age.Elapsed.TotalSeconds; } }
    }

    // QR (байт, сатҳи M, версияҳои 4–6 — то 106 ҳарф)
    internal static class Qr
    {
        private static readonly int[] Exp = new int[512], Log = new int[256];
        static Qr() { int x = 1; for (int i = 0; i < 255; i++) { Exp[i] = x; Log[x] = i; x <<= 1; if (x > 255) x ^= 0x11D; } for (int i = 255; i < 512; i++) Exp[i] = Exp[i - 255]; }
        private static byte[] Ecc(byte[] data, int n)
        {
            var g = new int[n + 1]; g[0] = 1; // зарибҳо аз дараҷаи калон
            for (int i = 0; i < n; i++) for (int j = i + 1; j > 0; j--) g[j] ^= g[j - 1] == 0 ? 0 : Exp[Log[g[j - 1]] + i];
            var r = new int[data.Length + n]; for (int i = 0; i < data.Length; i++) r[i] = data[i];
            for (int i = 0; i < data.Length; i++) { int c = r[i]; if (c == 0) continue; for (int j = 0; j <= n; j++) if (g[j] != 0) r[i + j] ^= Exp[Log[g[j]] + Log[c]]; }
            var e = new byte[n]; for (int i = 0; i < n; i++) e[i] = (byte)r[data.Length + i]; return e;
        }
        public static bool[,] Make(string text)
        {
            byte[] t = Encoding.UTF8.GetBytes(text); int v, blocks, dc, ec, pos;
            if (t.Length <= 62) { v = 4; blocks = 2; dc = 32; ec = 18; pos = 26; } else if (t.Length <= 84) { v = 5; blocks = 2; dc = 43; ec = 24; pos = 30; } else { v = 6; blocks = 4; dc = 27; ec = 16; pos = 34; }
            int cap = blocks * dc; var buf = new byte[cap]; int bit = 0;
            Action<int, int> put = delegate (int val, int n) { for (int i = n - 1; i >= 0; i--) { if (((val >> i) & 1) == 1) buf[bit >> 3] |= (byte)(128 >> (bit & 7)); bit++; } };
            put(4, 4); put(t.Length, 8); foreach (byte b in t) put(b, 8); if (bit + 4 <= cap * 8) bit += 4; bit = (bit + 7) / 8 * 8;
            for (int i = bit / 8, k = 0; i < cap; i++, k++) buf[i] = (byte)(k % 2 == 0 ? 236 : 17);
            var D = new byte[blocks][]; var E = new byte[blocks][];
            for (int i = 0; i < blocks; i++) { D[i] = new byte[dc]; Array.Copy(buf, i * dc, D[i], 0, dc); E[i] = Ecc(D[i], ec); }
            var all = new List<byte>(); for (int j = 0; j < dc; j++) for (int i = 0; i < blocks; i++) all.Add(D[i][j]); for (int j = 0; j < ec; j++) for (int i = 0; i < blocks; i++) all.Add(E[i][j]);
            int sz = v * 4 + 17; bool[,] best = null; int bestP = int.MaxValue;
            for (int mask = 0; mask < 8; mask++)
            {
                var m = new bool[sz, sz]; var f = new bool[sz, sz];
                Action<int, int, bool> set = delegate (int r, int c, bool on) { if (r >= 0 && c >= 0 && r < sz && c < sz) { m[r, c] = on; f[r, c] = true; } };
                foreach (Point q in new[] { new Point(0, 0), new Point(0, sz - 7), new Point(sz - 7, 0) })
                    for (int r = -1; r <= 7; r++) for (int c = -1; c <= 7; c++)
                        set(q.X + r, q.Y + c, r >= 0 && r <= 6 && (c == 0 || c == 6) || c >= 0 && c <= 6 && (r == 0 || r == 6) || r >= 2 && r <= 4 && c >= 2 && c <= 4);
                for (int r = -2; r <= 2; r++) for (int c = -2; c <= 2; c++) set(pos + r, pos + c, Math.Max(Math.Abs(r), Math.Abs(c)) != 1);
                for (int i = 8; i < sz - 8; i++) { if (!f[6, i]) set(6, i, i % 2 == 0); if (!f[i, 6]) set(i, 6, i % 2 == 0); }
                int fd = mask, rem = fd; for (int i = 0; i < 10; i++) rem = (rem << 1) ^ ((rem >> 9) * 0x537); int bits = ((fd << 10) | rem) ^ 0x5412; // сатҳи M = 00
                for (int i = 0; i < 15; i++)
                {
                    bool on = ((bits >> i) & 1) == 1;
                    if (i < 6) set(i, 8, on); else if (i < 8) set(i + 1, 8, on); else set(sz - 15 + i, 8, on);
                    if (i < 8) set(8, sz - 1 - i, on); else if (i < 9) set(8, 7, on); else set(8, 14 - i, on);
                }
                set(sz - 8, 8, true);
                int n = 0, dir = -1, row = sz - 1;
                for (int col = sz - 1; col > 0; col -= 2)
                {
                    if (col == 6) col--;
                    for (; row >= 0 && row < sz; row += dir)
                        for (int k = 0; k < 2; k++)
                        {
                            int c = col - k; if (f[row, c]) continue;
                            bool on = n < all.Count * 8 && ((all[n >> 3] >> (7 - (n & 7))) & 1) == 1; n++;
                            int a = row, b = c; bool inv = mask == 0 ? (a + b) % 2 == 0 : mask == 1 ? a % 2 == 0 : mask == 2 ? b % 3 == 0 : mask == 3 ? (a + b) % 3 == 0 : mask == 4 ? (a / 2 + b / 3) % 2 == 0
                                : mask == 5 ? a * b % 2 + a * b % 3 == 0 : mask == 6 ? (a * b % 2 + a * b % 3) % 2 == 0 : (a * b % 3 + (a + b) % 2) % 2 == 0;
                            m[row, c] = on ^ inv;
                        }
                    dir = -dir; row += dir;
                }
                int pen = 0, dark = 0;
                for (int r = 0; r < sz; r++) { int h = 0, w = 0; for (int c = 0; c < sz; c++) { if (m[r, c]) dark++; h = c > 0 && m[r, c] == m[r, c - 1] ? h + 1 : 1; if (h == 5) pen += 3; else if (h > 5) pen++; w = c > 0 && m[c, r] == m[c - 1, r] ? w + 1 : 1; if (w == 5) pen += 3; else if (w > 5) pen++; } }
                for (int r = 0; r < sz - 1; r++) for (int c = 0; c < sz - 1; c++) if (m[r, c] == m[r + 1, c] && m[r, c] == m[r, c + 1] && m[r, c] == m[r + 1, c + 1]) pen += 3;
                pen += Math.Abs(dark * 20 / (sz * sz) - 10) * 10;
                if (pen < bestP) { bestP = pen; best = m; }
            }
            return best;
        }
    }

    internal static class Win
    {
        public delegate IntPtr HookProc(int code, IntPtr w, IntPtr l);
        [StructLayout(LayoutKind.Sequential)] public struct KB { public uint vk, scan, flags, time; public IntPtr extra; }
        [DllImport("user32.dll", SetLastError = true)] public static extern IntPtr SetWindowsHookEx(int id, HookProc p, IntPtr mod, uint thread);
        [DllImport("user32.dll")] public static extern bool UnhookWindowsHookEx(IntPtr h);
        [DllImport("user32.dll")] public static extern IntPtr CallNextHookEx(IntPtr h, int code, IntPtr w, IntPtr l);
        [DllImport("kernel32.dll", CharSet = CharSet.Unicode)] public static extern IntPtr GetModuleHandle(string n);
        [DllImport("user32.dll")] public static extern short GetAsyncKeyState(int vk);
        [DllImport("user32.dll")] public static extern IntPtr GetForegroundWindow();
        [DllImport("user32.dll")] public static extern bool SetForegroundWindow(IntPtr h);
        [DllImport("user32.dll")] public static extern uint GetWindowThreadProcessId(IntPtr h, out uint pid);
        [DllImport("user32.dll")] public static extern bool AttachThreadInput(uint a, uint b, bool on);
        [DllImport("kernel32.dll")] public static extern uint GetCurrentThreadId();
        [DllImport("user32.dll")] public static extern bool SetWindowPos(IntPtr h, IntPtr after, int x, int y, int cx, int cy, uint flags);
        [DllImport("user32.dll")] public static extern bool ShowWindow(IntPtr h, int cmd);
        [DllImport("kernel32.dll")] public static extern uint SetThreadExecutionState(uint f);
        public static bool IsWindows { get { return Environment.OSVersion.Platform == PlatformID.Win32NT; } }

        private static IntPtr hook = IntPtr.Zero; private static HookProc keep;
        public static void Hook(bool on)
        {
            if (!IsWindows) return;
            if (on && hook == IntPtr.Zero) { keep = Proc; hook = SetWindowsHookEx(13, keep, GetModuleHandle(null), 0); }
            else if (!on && hook != IntPtr.Zero) { UnhookWindowsHookEx(hook); hook = IntPtr.Zero; }
        }
        private static IntPtr Proc(int code, IntPtr w, IntPtr l)
        {
            if (code >= 0)
            {
                var k = (KB)Marshal.PtrToStructure(l, typeof(KB)); bool alt = (k.flags & 0x20) != 0, ctrl = (GetAsyncKeyState(0x11) & 0x8000) != 0;
                // Win, Меню, Alt+Tab/Esc/F4/Space, Ctrl+Esc, Ctrl+Shift+Esc
                if (k.vk == 0x5B || k.vk == 0x5C || k.vk == 0x5D || alt && (k.vk == 0x09 || k.vk == 0x1B || k.vk == 0x73 || k.vk == 0x20) || ctrl && k.vk == 0x1B) return (IntPtr)1;
            }
            return CallNextHookEx(hook, code, w, l);
        }
        public static void Front(Form f)
        {
            if (!IsWindows || !f.IsHandleCreated) return;
            SetWindowPos(f.Handle, (IntPtr)(-1), 0, 0, 0, 0, 0x0001 | 0x0002 | 0x0040);
            IntPtr cur = GetForegroundWindow(); if (cur == f.Handle) return;
            uint pid, a = GetWindowThreadProcessId(cur, out pid), b = GetCurrentThreadId();
            bool at = a != b && a != 0 && AttachThreadInput(b, a, true);
            SetForegroundWindow(f.Handle); f.Activate();
            if (at) AttachThreadInput(b, a, false);
        }
    }

    internal static class Art
    {
        public static readonly Color Gold = Color.FromArgb(255, 212, 121);
        private static string family;
        private static string Family { get { if (family == null) { family = "Segoe UI"; try { using (var f = new FontFamily("Segoe UI")) { } } catch { family = FontFamily.GenericSansSerif.Name; } } return family; } }
        public static Font F(float px, bool bold) { return new Font(Family, Math.Max(8, px), bold ? FontStyle.Bold : FontStyle.Regular, GraphicsUnit.Pixel); }
        private static float Text(Graphics g, string s, float px, bool bold, Color c, RectangleF r, StringAlignment al)
        {
            using (Font f = F(px, bold)) using (var b = new SolidBrush(c)) using (var sf = new StringFormat { Alignment = al, Trimming = StringTrimming.EllipsisCharacter })
            { SizeF z = g.MeasureString(s, f, new SizeF(r.Width, r.Height), sf); g.DrawString(s, f, b, r, sf); return z.Height; }
        }
        public static GraphicsPath Round(RectangleF r, float d)
        {
            var p = new GraphicsPath(); p.AddArc(r.X, r.Y, d, d, 180, 90); p.AddArc(r.Right - d, r.Y, d, d, 270, 90); p.AddArc(r.Right - d, r.Bottom - d, d, d, 0, 90); p.AddArc(r.X, r.Bottom - d, d, d, 90, 90); p.CloseFigure(); return p;
        }
        public static void Back(Graphics g, Rectangle r) { using (var b = new LinearGradientBrush(new Rectangle(r.X - 1, r.Y - 1, r.Width + 2, r.Height + 2), Color.FromArgb(15, 86, 99), Color.FromArgb(4, 18, 22), 50f)) g.FillRectangle(b, r); }

        public static void Lock(Graphics g, Rectangle r, State s, bool net)
        {
            g.SmoothingMode = SmoothingMode.AntiAlias; g.TextRenderingHint = TextRenderingHint.AntiAliasGridFit; Back(g, r);
            float W = r.Width, H = r.Height, u = Math.Min(W / 100f, H / 56f); Color w = Color.White, dim = Color.FromArgb(205, 226, 230);
            if (s == null) { Text(g, "Атлас Клуб", 8 * u, true, w, new RectangleF(0, H * .36f, W, 12 * u), StringAlignment.Center); Text(g, "Пайваст мешавем…", 2.6f * u, false, dim, new RectangleF(0, H * .56f, W, 5 * u), StringAlignment.Center); }
            else if (!s.Paired)
            {
                Text(g, "Рамзи ин компютер", 2.8f * u, false, dim, new RectangleF(0, H * .24f, W, 5 * u), StringAlignment.Center);
                Text(g, s.Pin.Length == 6 ? s.Pin.Substring(0, 3) + " " + s.Pin.Substring(3) : s.Pin, 14 * u, true, Gold, new RectangleF(0, H * .32f, W, 20 * u), StringAlignment.Center);
                Text(g, "Дар касса: Толор → Танзим → Экран. Ин рамзро он ҷо нависед.", 2.6f * u, false, dim, new RectangleF(W * .1f, H * .68f, W * .8f, 9 * u), StringAlignment.Center);
            }
            else if (s.HasSession && s.Paused) { Text(g, "Таваққуф", 8 * u, true, w, new RectangleF(0, H * .36f, W, 12 * u), StringAlignment.Center); Text(g, s.Name, 2.8f * u, false, dim, new RectangleF(0, H * .58f, W, 5 * u), StringAlignment.Center); }
            else if (s.Off) { Text(g, s.Name, 7 * u, true, w, new RectangleF(0, H * .36f, W, 11 * u), StringAlignment.Center); Text(g, "Компютер ҳоло кор намекунад", 2.6f * u, false, dim, new RectangleF(0, H * .56f, W, 5 * u), StringAlignment.Center); }
            else
            {
                float x = W / 2 - 44 * u, y = H / 2 - 21 * u, lw = 50 * u;
                y += Text(g, s.Name, 2.8f * u, false, dim, new RectangleF(x, y, lw, 5 * u), StringAlignment.Near) + 1 * u;
                y += Text(g, s.Self ? "Скан кунед\nва бозӣ кунед" : "Барои оғоз ба\nкасса гӯед", 5.8f * u, true, w, new RectangleF(x - .5f * u, y, lw + 6 * u, 18 * u), StringAlignment.Near) + 1.6f * u;
                foreach (KeyValuePair<string, string> p in s.Packs)
                {
                    Text(g, p.Key, 2.1f * u, false, w, new RectangleF(x, y, 24 * u, 3.4f * u), StringAlignment.Near); Text(g, p.Value, 2.1f * u, true, Gold, new RectangleF(x + 20 * u, y, 14 * u, 3.4f * u), StringAlignment.Far);
                    y += 3.7f * u; using (var pen = new Pen(Color.FromArgb(48, 255, 255, 255), Math.Max(1, .1f * u))) g.DrawLine(pen, x, y, x + 34 * u, y); y += .7f * u;
                }
                if (s.Note != "")
                {
                    SizeF z; using (Font f = F(2 * u, true)) z = g.MeasureString(s.Note, f, (int)(46 * u)); var box = new RectangleF(x, y + 1.2f * u, z.Width + 3.4f * u, z.Height + 2 * u);
                    using (GraphicsPath gp = Round(box, 1.6f * u)) using (var b = new SolidBrush(Gold)) g.FillPath(b, gp);
                    Text(g, s.Note, 2 * u, true, Color.FromArgb(42, 28, 0), new RectangleF(box.X + 1.7f * u, box.Y + 1 * u, z.Width + u, z.Height + u), StringAlignment.Near);
                }
                if (s.Self && s.Code != "")
                {
                    bool[,] q = Qr.Make(Cfg.Site + "/play.html?c=" + s.Code); int n = q.GetLength(0); float cell = (float)Math.Max(2, Math.Floor(28 * u / (n + 6))), qs = cell * (n + 6), qx = (float)Math.Round(W / 2 + 44 * u - qs), qy = (float)Math.Round(H / 2 - qs / 2 - 2 * u);
                    using (GraphicsPath gp = Round(new RectangleF(qx, qy, qs, qs), 2.4f * u)) g.FillPath(Brushes.White, gp);
                    g.SmoothingMode = SmoothingMode.None; for (int a = 0; a < n; a++) for (int b = 0; b < n; b++) if (q[a, b]) g.FillRectangle(Brushes.Black, qx + (b + 3) * cell, qy + (a + 3) * cell, cell, cell); g.SmoothingMode = SmoothingMode.AntiAlias;
                    Text(g, "Камераи телефонро ба QR нигоҳ доред", 1.7f * u, false, dim, new RectangleF(qx - 4 * u, qy + qs + 1 * u, qs + 8 * u, 6 * u), StringAlignment.Center);
                }
            }
            if (s != null && s.Paired) { Text(g, s.Shop, 1.9f * u, false, dim, new RectangleF(W / 2 - 44 * u, H - 5 * u, 50 * u, 4 * u), StringAlignment.Near); Text(g, State.Hm(s.ServerNow), 1.9f * u, false, dim, new RectangleF(W / 2 + 24 * u, H - 5 * u, 20 * u, 4 * u), StringAlignment.Far); }
            if (!net) { using (var b = new SolidBrush(Color.FromArgb(122, 31, 31))) g.FillRectangle(b, 0, 0, W, 4 * u); Text(g, "Интернет нест — пайваст мешавем…", 1.8f * u, false, w, new RectangleF(0, .7f * u, W, 3.4f * u), StringAlignment.Center); }
        }
    }

    internal sealed class LockForm : Form
    {
        private readonly Locker app; private readonly bool main; private readonly LinkLabel staff;
        public LockForm(Locker a, Screen sc, bool primary)
        {
            app = a; main = primary; FormBorderStyle = FormBorderStyle.None; StartPosition = FormStartPosition.Manual; Bounds = sc.Bounds; ShowInTaskbar = false; TopMost = true; BackColor = Color.FromArgb(4, 18, 22); Text = "Атлас Клуб"; KeyPreview = true;
            SetStyle(ControlStyles.AllPaintingInWmPaint | ControlStyles.UserPaint | ControlStyles.OptimizedDoubleBuffer | ControlStyles.ResizeRedraw, true);
            if (main)
            {
                staff = new LinkLabel { Text = "Корманд", AutoSize = true, BackColor = Color.Transparent, LinkColor = Color.FromArgb(120, 160, 168), ActiveLinkColor = Color.White, LinkBehavior = LinkBehavior.HoverUnderline, Font = Art.F(Math.Max(13, sc.Bounds.Height / 68f), false), TabStop = false };
                staff.LinkClicked += delegate { app.Staff(this); }; Controls.Add(staff); staff.Location = new Point(14, 12);
            }
        }
        protected override void OnPaint(PaintEventArgs e) { if (main) Art.Lock(e.Graphics, ClientRectangle, app.S, app.Net); else Art.Back(e.Graphics, ClientRectangle); }
        protected override void OnFormClosing(FormClosingEventArgs e) { if (!app.Quit && e.CloseReason == CloseReason.UserClosing) e.Cancel = true; base.OnFormClosing(e); }
    }

    // вақт дар гӯшаи экран: клик аз байни он мегузарад
    internal sealed class Pill : Form
    {
        private string text = "", sub = ""; private bool warn;
        public Pill()
        {
            FormBorderStyle = FormBorderStyle.None; StartPosition = FormStartPosition.Manual; ShowInTaskbar = false; TopMost = true; Opacity = 0.88; BackColor = Color.FromArgb(10, 40, 47);
            SetStyle(ControlStyles.AllPaintingInWmPaint | ControlStyles.UserPaint | ControlStyles.OptimizedDoubleBuffer, true);
        }
        protected override bool ShowWithoutActivation { get { return true; } }
        protected override CreateParams CreateParams { get { CreateParams p = base.CreateParams; p.ExStyle |= 0x20 | 0x80 | 0x80000 | 0x8000000; return p; } } // TRANSPARENT, TOOLWINDOW, LAYERED, NOACTIVATE
        public void Put(string t, string s, bool w)
        {
            if (t == text && s == sub && w == warn && Visible) return; bool resize = s != sub || t.Length != text.Length || !Visible; text = t; sub = s; warn = w; BackColor = warn ? Color.FromArgb(138, 75, 6) : Color.FromArgb(10, 40, 47);
            Rectangle a = Screen.PrimaryScreen.WorkingArea; float k = Math.Max(1f, a.Height / 1000f); int wd = (int)((sub == "" ? 118 : 430) * k), h = (int)((sub == "" ? 38 : 84) * k);
            if (resize) { Bounds = new Rectangle(a.Right - wd - 14, a.Top + 12, wd, h); using (GraphicsPath p = Art.Round(new RectangleF(0, 0, wd, h), 18 * k)) Region = new Region(p); }
            if (!Visible) Show(); if (Win.IsWindows) Win.SetWindowPos(Handle, (IntPtr)(-1), 0, 0, 0, 0, 0x0001 | 0x0002 | 0x0010); Invalidate();
        }
        protected override void OnPaint(PaintEventArgs e)
        {
            Graphics g = e.Graphics; g.TextRenderingHint = TextRenderingHint.AntiAliasGridFit; float k = Math.Max(1f, Screen.PrimaryScreen.WorkingArea.Height / 1000f);
            using (var sf = new StringFormat { Alignment = StringAlignment.Center, LineAlignment = StringAlignment.Center })
            {
                using (Font f = Art.F((sub == "" ? 20 : 26) * k, true)) g.DrawString(text, f, Brushes.White, new RectangleF(0, 0, Width, sub == "" ? Height : Height * .52f), sf);
                if (sub != "") using (Font f = Art.F(16 * k, false)) g.DrawString(sub, f, Brushes.White, new RectangleF(0, Height * .48f, Width, Height * .46f), sf);
            }
        }
    }

    internal sealed class StaffDialog : Form
    {
        public string Result = ""; private readonly TextBox box; private readonly Label msg; private static int fails; private static DateTime until;
        public StaffDialog()
        {
            Text = "Корманд"; FormBorderStyle = FormBorderStyle.FixedDialog; MaximizeBox = MinimizeBox = false; StartPosition = FormStartPosition.CenterScreen; TopMost = true; ShowInTaskbar = false; ClientSize = new Size(360, 190); Font = Art.F(15, false);
            Controls.Add(new Label { Text = "Рамзи соҳибкор", Location = new Point(20, 18), AutoSize = true });
            box = new TextBox { Location = new Point(20, 44), Width = 320, UseSystemPasswordChar = true }; Controls.Add(box);
            msg = new Label { Location = new Point(20, 78), Size = new Size(320, 40), ForeColor = Color.Firebrick, Text = Cfg.HasPass ? "" : "Рамз гузошта нашудааст — барномаро аз нав насб кунед." }; Controls.Add(msg);
            var open = new Button { Text = "Кушодан 15 дақиқа", Location = new Point(20, 130), Size = new Size(160, 40) }; open.Click += delegate { Try("open"); };
            var exit = new Button { Text = "Пӯшидани барнома", Location = new Point(188, 130), Size = new Size(152, 40) }; exit.Click += delegate { Try("exit"); };
            Controls.Add(open); Controls.Add(exit); AcceptButton = open; var esc = new Button { Size = Size.Empty, TabStop = false }; esc.Click += delegate { Close(); }; Controls.Add(esc); CancelButton = esc;
        }
        private void Try(string r)
        {
            if (DateTime.UtcNow < until) { msg.Text = "Бисёр хато шуд. Як дақиқа интизор шавед."; return; }
            if (!Cfg.CheckPass(box.Text)) { if (++fails >= 5) { fails = 0; until = DateTime.UtcNow.AddMinutes(1); } msg.Text = "Рамз нодуруст аст."; box.SelectAll(); box.Focus(); return; }
            fails = 0; Result = r; Close();
        }
    }

    internal sealed class Locker : ApplicationContext
    {
        public State S; public bool Net = true, Quit; private readonly string key; private readonly List<LockForm> locks = new List<LockForm>(); private readonly Pill pill = new Pill(); private readonly Control ui = new Control();
        private readonly Stopwatch staff = new Stopwatch(); private int staffSec, bad; private bool? locked; private string warned = "", drawn = ""; private readonly Stopwatch note = new Stopwatch(); private string noteText = ""; private volatile bool dialog; private readonly AutoResetEvent wake = new AutoResetEvent(false);

        public Locker(string k)
        {
            key = k; ui.CreateControl(); IntPtr force = ui.Handle; Apply();
            new Thread(Poll) { IsBackground = true, Name = "poll" }.Start();
            var t = new Timer { Interval = 400 }; t.Tick += delegate { Apply(); }; t.Start();
        }
        private void Poll()
        {
            string ua = "AtlasClub/1.0 " + Environment.OSVersion.Version + " " + Environment.MachineName;
            for (; ; )
            {
                State n = null;
                try
                {
                    var q = (HttpWebRequest)WebRequest.Create(Cfg.Api + "/rest/v1/rpc/club_screen_state"); q.Method = "POST"; q.Timeout = 12000; q.ReadWriteTimeout = 12000; q.ContentType = "application/json"; q.Headers["apikey"] = Cfg.Key; q.Headers["Authorization"] = "Bearer " + Cfg.Key;
                    byte[] b = Encoding.UTF8.GetBytes(new JavaScriptSerializer().Serialize(new Dictionary<string, object> { { "p_key", key }, { "p_kind", "pc" }, { "p_ua", ua } }));
                    using (Stream st = q.GetRequestStream()) st.Write(b, 0, b.Length);
                    using (WebResponse r = q.GetResponse()) using (var rd = new StreamReader(r.GetResponseStream(), Encoding.UTF8)) n = State.Parse(rd.ReadToEnd());
                }
                catch { }
                try { ui.BeginInvoke((MethodInvoker)delegate { if (n != null) { S = n; bad = 0; } else bad++; Net = bad < 3; Apply(); }); } catch { }
                wake.WaitOne(n == null ? 5000 : 3500);
            }
        }
        private void Build()
        {
            foreach (LockForm f in locks) { f.Hide(); f.Dispose(); } locks.Clear();
            foreach (Screen sc in Screen.AllScreens) { var f = new LockForm(this, sc, sc.Primary); if (sc.Primary) locks.Insert(0, f); else locks.Add(f); }
        }
        private bool Same() { Screen[] a = Screen.AllScreens; if (a.Length != locks.Count) return false; foreach (Screen sc in a) { bool ok = false; foreach (LockForm f in locks) if (f.Bounds == sc.Bounds) ok = true; if (!ok) return false; } return true; }
        public void Apply()
        {
            if (Quit) return; bool byStaff = staff.IsRunning && staff.Elapsed.TotalSeconds < staffSec; if (staff.IsRunning && !byStaff) staff.Reset();
            bool lk = !(S != null && S.IsOpen) && !byStaff;
            if (lk != locked)
            {
                locked = lk; Win.Hook(lk); if (Win.IsWindows) Win.SetThreadExecutionState(0x80000000u | (lk ? 3u : 0u));
                if (lk) { pill.Hide(); Build(); foreach (LockForm f in locks) f.Show(); drawn = ""; if (!dialog) Win.Front(locks[0]); wake.Set(); }
                else { foreach (LockForm f in locks) f.Hide(); }
            }
            if (lk)
            {
                if (!Same()) { Build(); foreach (LockForm f in locks) f.Show(); drawn = ""; }
                string d = S == null ? "-" + Net : S.Paired + S.Pin + S.Name + S.Code + S.Self + S.Note + S.Off + S.Paused + S.Packs.Count + (S.Packs.Count > 0 ? S.Packs[0].Value : "") + State.Hm(S.ServerNow) + Net; if (d != drawn) { drawn = d; locks[0].Invalidate(); }
                if (!dialog) { for (int i = locks.Count - 1; i > 0; i--) if (Win.IsWindows) Win.SetWindowPos(locks[i].Handle, (IntPtr)(-1), 0, 0, 0, 0, 0x0001 | 0x0002 | 0x0010); Win.Front(locks[0]); }
                return;
            }
            if (byStaff || S == null || !S.HasSession) { double l = byStaff ? staffSec - staff.Elapsed.TotalSeconds : -1; pill.Put(l < 0 ? "Хизмат" : "Хизмат " + State.Clock(l).Substring(2), "", false); return; }
            double left = S.Left; string w = S.SessionId + S.Ends.Ticks.ToString();
            if (S.Timed && left <= 300 && left > 60 && warned != w + "5") { warned = w + "5"; Say("5 дақиқа монд. QR-и телефонро кушоед ва дароз кунед."); }
            if (S.Timed && left <= 60 && warned != w + "1") { warned = w + "1"; Say("1 дақиқа монд! Бозиро нигоҳ доред."); }
            bool n = note.IsRunning && note.Elapsed.TotalSeconds < 12; pill.Put(S.Timed ? State.Clock(left) : State.Clock(S.Spent), n ? noteText : "", S.Timed && left <= 300);
        }
        private void Say(string t) { noteText = t; note.Reset(); note.Start(); try { System.Media.SystemSounds.Exclamation.Play(); } catch { } }
        public void Staff(Form owner)
        {
            if (dialog) return; dialog = true;
            try
            {
                using (var d = new StaffDialog()) { d.ShowDialog(owner); if (d.Result == "open") { staffSec = 900; staff.Reset(); staff.Start(); } else if (d.Result == "exit") { Quit = true; Win.Hook(false); if (Win.IsWindows) Win.SetThreadExecutionState(0x80000000u); foreach (LockForm f in locks) f.Close(); pill.Close(); ExitThread(); } }
            }
            finally { dialog = false; }
            Apply();
        }
    }

    internal static class Program
    {
        [STAThread]
        private static int Main(string[] a)
        {
            try { ServicePointManager.SecurityProtocol = (SecurityProtocolType)3072; } catch { } // TLS 1.2
            if (a.Length == 2 && a[0] == "--setpass") { try { Cfg.SetPass(a[1]); return 0; } catch { return 2; } }
            if (a.Length == 2 && a[0] == "--checkpass") return Cfg.HasPass && Cfg.CheckPass(a[1]) ? 0 : 3;
            Application.EnableVisualStyles(); Application.SetCompatibleTextRenderingDefault(false);
            if (a.Length == 4 && a[0] == "--shot") // --shot ҳолат.json расм.png 1920x1080 — барои санҷиш
            {
                string[] z = a[3].Split('x'); using (var b = new Bitmap(int.Parse(z[0]), int.Parse(z[1]))) { using (Graphics g = Graphics.FromImage(b)) Art.Lock(g, new Rectangle(0, 0, b.Width, b.Height), a[1] == "-" ? null : State.Parse(File.ReadAllText(a[1], Encoding.UTF8)), true); b.Save(a[2], System.Drawing.Imaging.ImageFormat.Png); }
                return 0;
            }
            bool first; using (var m = new Mutex(true, "Local\\AtlasClub", out first))
            {
                if (!first) return 0; string api; if (Cfg.Read().TryGetValue("api", out api) && api.StartsWith("http")) Cfg.Api = api.TrimEnd('/');
                Application.ThreadException += delegate { }; Application.Run(new Locker(Cfg.ScreenKey())); return 0;
            }
        }
    }
}
