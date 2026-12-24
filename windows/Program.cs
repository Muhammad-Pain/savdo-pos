// «Атлас — касса» барои Windows.
// Кассаро дар равзанаи алоҳида (бе навори браузер) бо муҳаррики Microsoft Edge ё Google Chrome мекушояд:
//  • ҳама имкониятҳои сайт: принтерҳои USB/COM/Bluetooth, сканер, микрофон ва ёрдамчии овозӣ;
//  • бе интернет то 24 соат кор мекунад (service worker) ва баъд маълумотро худкор мефиристад;
//  • чек бе тирезаи иловагӣ ба принтери асосии Windows чоп мешавад (--kiosk-printing);
//  • маълумоти касса дар профили алоҳида меистад — бо браузери шахсӣ омехта намешавад;
//  • «ёвар» (Bridge.cs): чек, стикер, қуттии пул ва тарозу бевосита, бе ёрии браузер.
using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.IO;
using System.Reflection;
using System.Text;
using System.Threading;
using System.Windows.Forms;
using Microsoft.Win32;

namespace AtlasKassa
{
    internal static class Program
    {
        private const string Site = "https://atlas-kassa.vercel.app/";

        [STAThread]
        private static int Main(string[] args)
        {
            try
            {
                string dir = Path.GetDirectoryName(Assembly.GetExecutingAssembly().Location) ?? ".";
                Dictionary<string, string> ini = ReadIni(Path.Combine(dir, "atlas.ini"));

                if (Array.IndexOf(args, "--bridge") >= 0) { Helper(ini, null); return 0; }   // танҳо ёвар (санҷиш, браузери дигар)

                string page = "index.html";
                foreach (string a in args)
                {
                    if (a == "--market") page = "market.html";
                    else if (a == "--courier") page = "courier.html";
                }
                string url = Site + page + "?app=win&wv=2";

                string data = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData), "AtlasKassa", "Browser");
                Directory.CreateDirectory(data);

                string browser = Get(ini, "browser", "auto");
                string exe = null;
                if (browser != "chrome") exe = FindBrowser("msedge.exe", @"Microsoft\Edge\Application\msedge.exe");
                if (exe == null) exe = FindBrowser("chrome.exe", @"Google\Chrome\Application\chrome.exe");
                if (exe == null && browser == "chrome") exe = FindBrowser("msedge.exe", @"Microsoft\Edge\Application\msedge.exe");

                if (exe == null)
                {
                    // Edge ва Chrome нестанд (хеле кам) — дар браузери асосӣ мекушоем
                    Process.Start(new ProcessStartInfo(url) { UseShellExecute = true });
                    return 0;
                }

                var argv = new List<string>
                {
                    "--app=" + Quote(url),
                    "--user-data-dir=" + Quote(data),
                    "--no-first-run",
                    "--no-default-browser-check",
                    "--start-maximized",
                    "--autoplay-policy=no-user-gesture-required",
                    // касса дар паси тирезаи дигар ҳам кор мекунад: занги фармоиш ва тарозу намеистанд
                    "--disable-background-timer-throttling",
                    "--disable-backgrounding-occluded-windows",
                    "--disable-renderer-backgrounding",
                    // пайваст ба «ёвар» (127.0.0.1) бе пурсиш
                    "--disable-features=Translate,msEdgeSidebarV2,msUndersideButton,msImplicitSignin,msEdgeShopping,EdgeCollections,LocalNetworkAccessChecks,LocalNetworkAccessChecksWarn,LocalNetworkAccessChecksSplitPermissions,PrivateNetworkAccessSendPreflights,PrivateNetworkAccessRespectPreflightResults,BlockInsecurePrivateNetworkRequests",
                };
                if (Get(ini, "silent_print", "1") != "0") argv.Add("--kiosk-printing");
                if (Get(ini, "fullscreen", "0") == "1") argv.Add("--start-fullscreen");

                Process br = Process.Start(new ProcessStartInfo(exe, string.Join(" ", argv)) { UseShellExecute = false, WorkingDirectory = dir });
                Helper(ini, br);
                return 0;
            }
            catch (Exception e)
            {
                MessageBox.Show("Касса кушода нашуд:\n" + e.Message + "\n\nСайт: " + Site, "Атлас — касса", MessageBoxButtons.OK, MessageBoxIcon.Error);
                return 1;
            }
        }

        // Ёвар то вақте касса кушода аст кор мекунад; дар як вақт танҳо якто
        private static void Helper(Dictionary<string, string> ini, Process browser)
        {
            bool mine;
            using (var mx = new Mutex(true, @"Local\AtlasKassaBridge", out mine))
            {
                if (!mine) return;
                var b = new Bridge(Get(ini, "origin", Site));
                if (!b.Start()) return;
                while (true)
                {
                    Thread.Sleep(3000);
                    bool open = false; try { open = browser != null && !browser.HasExited; } catch { /* */ }
                    if (!open && (DateTime.UtcNow - b.LastSeen).TotalSeconds > 200) break;
                }
                GC.KeepAlive(mx);
            }
        }

        private static string Quote(string s)
        {
            return "\"" + s.Replace("\"", "") + "\"";
        }

        private static string Get(Dictionary<string, string> d, string k, string def)
        {
            string v;
            return d.TryGetValue(k, out v) && !string.IsNullOrEmpty(v) ? v : def;
        }

        // atlas.ini: сатрҳои «калид=қимат» (насбкунанда менависад)
        private static Dictionary<string, string> ReadIni(string path)
        {
            var d = new Dictionary<string, string>(StringComparer.OrdinalIgnoreCase);
            try
            {
                if (!File.Exists(path)) return d;
                foreach (string raw in File.ReadAllLines(path, Encoding.UTF8))
                {
                    string line = raw.Trim();
                    if (line.Length == 0 || line[0] == ';' || line[0] == '#' || line[0] == '[') continue;
                    int i = line.IndexOf('=');
                    if (i > 0) d[line.Substring(0, i).Trim()] = line.Substring(i + 1).Trim();
                }
            }
            catch { /* бе танзимот ҳам кор мекунад */ }
            return d;
        }

        private static string FindBrowser(string exeName, string relative)
        {
            foreach (RegistryHive hive in new[] { RegistryHive.CurrentUser, RegistryHive.LocalMachine })
            {
                foreach (RegistryView view in new[] { RegistryView.Registry64, RegistryView.Registry32 })
                {
                    try
                    {
                        using (RegistryKey root = RegistryKey.OpenBaseKey(hive, view))
                        using (RegistryKey k = root.OpenSubKey(@"SOFTWARE\Microsoft\Windows\CurrentVersion\App Paths\" + exeName))
                        {
                            string v = k == null ? null : k.GetValue(null) as string;
                            if (!string.IsNullOrEmpty(v))
                            {
                                v = v.Trim().Trim('"');
                                if (File.Exists(v)) return v;
                            }
                        }
                    }
                    catch { /* калид нест */ }
                }
            }
            foreach (Environment.SpecialFolder f in new[] { Environment.SpecialFolder.ProgramFilesX86, Environment.SpecialFolder.ProgramFiles, Environment.SpecialFolder.LocalApplicationData })
            {
                string root = Environment.GetFolderPath(f);
                if (string.IsNullOrEmpty(root)) continue;
                string p = Path.Combine(root, relative);
                if (File.Exists(p)) return p;
            }
            return null;
        }
    }
}
