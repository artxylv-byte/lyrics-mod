# Artlyrics bass listener for Windows.
#
# Listens to what the computer is playing (the same sound going to the speakers or headphones, through Windows'
# own "loopback" capture) so the lyrics and the main menu can move with the bass and the beat. It mixes the sound
# down to one quiet channel at 12,000 samples a second and passes it straight to the Artlyrics Minecraft mod,
# which only measures how strong the low end is. Nothing is recorded, saved or sent anywhere. Started by the mod
# while a song plays; it exits on its own when Minecraft closes.
param(
    [int]$ParentPid = 0
)

$ErrorActionPreference = 'Stop'

$code = @'
using System;
using System.Diagnostics;
using System.IO;
using System.Runtime.InteropServices;
using System.Threading;

namespace ArtlyricsAudio {
    [ComImport, Guid("BCDE0395-E52F-467C-8E3D-C4579291692E")]
    class MMDeviceEnumeratorCom { }

    [ComImport, Guid("A95664D2-9614-4F35-A746-DE8DB63617E6"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
    interface IMMDeviceEnumerator {
        [PreserveSig] int EnumAudioEndpoints(int dataFlow, int stateMask, out IntPtr devices);
        [PreserveSig] int GetDefaultAudioEndpoint(int dataFlow, int role, out IMMDevice device);
    }

    [ComImport, Guid("D666063F-1587-4E43-81F1-B948E807363F"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
    interface IMMDevice {
        [PreserveSig] int Activate(ref Guid iid, int clsCtx, IntPtr activationParams, [MarshalAs(UnmanagedType.IUnknown)] out object iface);
        [PreserveSig] int OpenPropertyStore(int access, out IntPtr properties);
        [PreserveSig] int GetId([MarshalAs(UnmanagedType.LPWStr)] out string id);
    }

    [ComImport, Guid("1CB9AD4C-DBFA-4c32-B178-C2F568A703B2"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
    interface IAudioClient {
        [PreserveSig] int Initialize(int shareMode, int streamFlags, long bufferDuration, long periodicity, IntPtr format, IntPtr sessionGuid);
        [PreserveSig] int GetBufferSize(out uint frames);
        [PreserveSig] int GetStreamLatency(out long latency);
        [PreserveSig] int GetCurrentPadding(out uint padding);
        [PreserveSig] int IsFormatSupported(int shareMode, IntPtr format, out IntPtr closest);
        [PreserveSig] int GetMixFormat(out IntPtr format);
        [PreserveSig] int GetDevicePeriod(out long defaultPeriod, out long minimumPeriod);
        [PreserveSig] int Start();
        [PreserveSig] int Stop();
        [PreserveSig] int Reset();
        [PreserveSig] int SetEventHandle(IntPtr handle);
        [PreserveSig] int GetService(ref Guid iid, [MarshalAs(UnmanagedType.IUnknown)] out object service);
    }

    [ComImport, Guid("C8ADBD64-E71E-48a0-A4DE-185C395CD317"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
    interface IAudioCaptureClient {
        [PreserveSig] int GetBuffer(out IntPtr data, out uint frames, out uint flags, out ulong devicePosition, out ulong qpcPosition);
        [PreserveSig] int ReleaseBuffer(uint frames);
        [PreserveSig] int GetNextPacketSize(out uint frames);
    }

    public static class Listener {
        const int RENDER = 0;
        const int MULTIMEDIA = 1;
        const int CLSCTX_ALL = 23;
        const int SHARED = 0;
        const int LOOPBACK = 0x00020000;
        const int SILENT = 2;

        static Stream output;
        static readonly byte[] chunk = new byte[12 + 2 * 4096];
        static int count;
        static int chunkRate;

        public static void Run(int parentPid) {
            string error = null;
            // Windows' sound objects are happiest on a thread of their own.
            Thread t = new Thread(() => {
                try { Loop(parentPid); } catch (Exception e) { error = e.Message; }
            });
            t.SetApartmentState(ApartmentState.MTA);
            t.IsBackground = true;
            t.Start();
            t.Join();
            if (error != null) {
                Console.Error.WriteLine(error);
            }
        }

        static void Loop(int parentPid) {
            Process parent = null;
            if (parentPid > 0) {
                try { parent = Process.GetProcessById(parentPid); } catch (ArgumentException) { return; }
            }
            output = Console.OpenStandardOutput();
            while (true) {
                if (parent != null && parent.HasExited) {
                    return;
                }
                if (Capture(parent)) {
                    return;
                }
                // No speakers right now, or they changed: try again in a moment.
                Thread.Sleep(1000);
            }
        }

        /** Listens until something changes; true means stop for good (Minecraft closed). */
        static bool Capture(Process parent) {
            IMMDeviceEnumerator devices = (IMMDeviceEnumerator) new MMDeviceEnumeratorCom();
            IMMDevice device;
            if (devices.GetDefaultAudioEndpoint(RENDER, MULTIMEDIA, out device) != 0 || device == null) {
                return false;
            }
            string id;
            device.GetId(out id);
            Guid clientId = new Guid("1CB9AD4C-DBFA-4c32-B178-C2F568A703B2");
            object o;
            if (device.Activate(ref clientId, CLSCTX_ALL, IntPtr.Zero, out o) != 0) {
                return false;
            }
            IAudioClient client = (IAudioClient) o;
            IntPtr format;
            if (client.GetMixFormat(out format) != 0) {
                return false;
            }
            int tag = Marshal.ReadInt16(format, 0) & 0xFFFF;
            int channels = Math.Max(1, (int) Marshal.ReadInt16(format, 2));
            int rate = Marshal.ReadInt32(format, 4);
            int blockAlign = Marshal.ReadInt16(format, 12);
            int bits = Marshal.ReadInt16(format, 14);
            bool isFloat = tag == 3 || (tag == 0xFFFE && Marshal.ReadInt32(format, 24) == 3);
            int hr = client.Initialize(SHARED, LOOPBACK, 2000000, 0, format, IntPtr.Zero);
            Marshal.FreeCoTaskMem(format);
            if (hr != 0) {
                return false;
            }
            Guid captureId = new Guid("C8ADBD64-E71E-48a0-A4DE-185C395CD317");
            object c;
            if (client.GetService(ref captureId, out c) != 0) {
                return false;
            }
            IAudioCaptureClient capture = (IAudioCaptureClient) c;
            int step = blockAlign / channels;
            int factor = Math.Max(1, (int) Math.Round(rate / 12000.0));
            chunkRate = rate / factor;
            double sum = 0;
            int summed = 0;
            byte[] raw = new byte[0];
            DateTime lastCheck = DateTime.UtcNow;
            if (client.Start() != 0) {
                return false;
            }
            try {
                while (true) {
                    Thread.Sleep(10);
                    if ((DateTime.UtcNow - lastCheck).TotalSeconds >= 2) {
                        lastCheck = DateTime.UtcNow;
                        if (parent != null && parent.HasExited) {
                            return true;
                        }
                        // Follow the sound when it moves to other speakers or headphones.
                        IMMDevice now;
                        string nowId = null;
                        if (devices.GetDefaultAudioEndpoint(RENDER, MULTIMEDIA, out now) == 0 && now != null) {
                            now.GetId(out nowId);
                        }
                        if (nowId != id) {
                            return false;
                        }
                    }
                    uint packet;
                    if (capture.GetNextPacketSize(out packet) != 0) {
                        return false;
                    }
                    while (packet > 0) {
                        IntPtr data;
                        uint frames, flags;
                        ulong position, qpc;
                        if (capture.GetBuffer(out data, out frames, out flags, out position, out qpc) != 0) {
                            return false;
                        }
                        int bytes = (int) frames * blockAlign;
                        bool silent = (flags & SILENT) != 0;
                        if (!silent && bytes > 0) {
                            if (raw.Length < bytes) {
                                raw = new byte[bytes];
                            }
                            Marshal.Copy(data, raw, 0, bytes);
                        }
                        capture.ReleaseBuffer(frames);
                        for (int i = 0; i < frames; i++) {
                            double mono = 0;
                            if (!silent) {
                                int at = i * blockAlign;
                                for (int ch = 0; ch < channels; ch++) {
                                    mono += Sample(raw, at + ch * step, bits, isFloat);
                                }
                                mono /= channels;
                            }
                            sum += mono;
                            if (++summed == factor) {
                                if (!Add(sum / factor)) {
                                    return true;
                                }
                                sum = 0;
                                summed = 0;
                            }
                        }
                        if (capture.GetNextPacketSize(out packet) != 0) {
                            return false;
                        }
                    }
                    if (!Send()) {
                        return true;
                    }
                }
            } finally {
                client.Stop();
                Marshal.ReleaseComObject(capture);
                Marshal.ReleaseComObject(client);
                Marshal.ReleaseComObject(device);
                Marshal.ReleaseComObject(devices);
            }
        }

        static double Sample(byte[] b, int at, int bits, bool isFloat) {
            if (isFloat && bits == 32) {
                return BitConverter.ToSingle(b, at);
            }
            if (bits == 16) {
                return BitConverter.ToInt16(b, at) / 32768.0;
            }
            if (bits == 24) {
                return (b[at] | (b[at + 1] << 8) | ((sbyte) b[at + 2] << 16)) / 8388608.0;
            }
            if (bits == 32) {
                return BitConverter.ToInt32(b, at) / 2147483648.0;
            }
            return 0;
        }

        static bool Add(double v) {
            if (count >= 4096 && !Send()) {
                return false;
            }
            int s = (int) Math.Round(Math.Max(-1.0, Math.Min(1.0, v)) * 32767);
            chunk[12 + 2 * count] = (byte) s;
            chunk[13 + 2 * count] = (byte) (s >> 8);
            count++;
            return true;
        }

        /** Sends what's gathered: "ALP1", the sample rate, how many samples, then the samples. False once Minecraft stops reading. */
        static bool Send() {
            if (count == 0) {
                return true;
            }
            chunk[0] = (byte) 'A';
            chunk[1] = (byte) 'L';
            chunk[2] = (byte) 'P';
            chunk[3] = (byte) '1';
            BitConverter.GetBytes(chunkRate).CopyTo(chunk, 4);
            BitConverter.GetBytes(count).CopyTo(chunk, 8);
            try {
                output.Write(chunk, 0, 12 + 2 * count);
                output.Flush();
            } catch (IOException) {
                return false;
            }
            count = 0;
            return true;
        }
    }
}
'@

try {
    Add-Type -TypeDefinition $code -Language CSharp
    [ArtlyricsAudio.Listener]::Run($ParentPid)
} catch {
    [Console]::Error.WriteLine($_.Exception.Message)
    exit 1
}
