package client.hatang;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.InterfaceAddress;
import java.net.MulticastSocket;
import java.net.NetworkInterface;
import java.net.SocketException;
import java.net.SocketTimeoutException;
import java.net.StandardSocketOptions;
import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/** Kênh LAN tạm thời. Tên hiển thị do người gửi khai báo. */
public final class UdpLan implements AutoCloseable {
    public static final int CONG_BROADCAST = 4041;
    public static final int CONG_MULTICAST = 4042;
    public static final String DIA_CHI_NHOM = "239.255.40.40";
    public static final int MAX_TEN_UTF8 = 80;
    public static final int MAX_NOI_DUNG_UTF8 = 960;

    private static final int DAU_GOI = 0x4e584c31; // NXL1
    private static final int CO_HEADER = Integer.BYTES + Short.BYTES * 2;
    private static final int CO_GOI_TOI_DA = CO_HEADER + MAX_TEN_UTF8 + MAX_NOI_DUNG_UTF8;
    private static final int GOI_MOI_DOT = 80;
    private static final int CHO_NHAN_MILI_GIAY = 200;

    public enum CheDo {
        BROADCAST, MULTICAST
    }

    public record Mang(NetworkInterface giaoDien, Inet4Address diaChi, Inet4Address broadcast) {
        @Override
        public String toString() {
            String ten = giaoDien.getDisplayName();
            return (ten == null ? giaoDien.getName() : ten) + " · " + diaChi.getHostAddress();
        }
    }

    public record Tin(String ten, String noiDung) {
    }

    private final DatagramSocket socketNhan;
    private final DatagramSocket socketGui;
    private final InetSocketAddress dich;
    private final InetSocketAddress nhom;
    private final NetworkInterface giaoDien;
    private final int matNa;
    private final int diaChiMang;
    private final Consumer<Tin> khiNhan;
    private final Consumer<IOException> khiLoi;
    private final AtomicBoolean daDong = new AtomicBoolean();
    private final ThreadPoolExecutor luongGui = new ThreadPoolExecutor(
            1, 1, 0, TimeUnit.SECONDS, new ArrayBlockingQueue<>(16), viec -> {
        Thread luong = new Thread(viec, "nexus-udp-lan-gui");
        luong.setDaemon(true);
        return luong;
    });

    private UdpLan(DatagramSocket socketNhan, DatagramSocket socketGui, InetSocketAddress dich,
                   InetSocketAddress nhom, Mang mang, int prefix, Consumer<Tin> khiNhan,
                   Consumer<IOException> khiLoi) {
        this.socketNhan = socketNhan;
        this.socketGui = socketGui;
        this.dich = dich;
        this.nhom = nhom;
        this.giaoDien = mang.giaoDien();
        this.matNa = -1 << (Integer.SIZE - prefix);
        this.diaChiMang = soDiaChi(mang.diaChi()) & matNa;
        this.khiNhan = khiNhan;
        this.khiLoi = khiLoi;
    }

    public static List<Mang> cacMang() throws SocketException {
        List<Mang> mang = new ArrayList<>();
        var interfaces = NetworkInterface.getNetworkInterfaces();
        while (interfaces != null && interfaces.hasMoreElements()) {
            NetworkInterface giaoDien = interfaces.nextElement();
            if (!giaoDien.isUp() || giaoDien.isLoopback()) {
                continue;
            }
            boolean multicast = giaoDien.supportsMulticast();
            for (InterfaceAddress diaChi : giaoDien.getInterfaceAddresses()) {
                if (!(diaChi.getAddress() instanceof Inet4Address ipv4) || diaChi.getNetworkPrefixLength() <= 0) {
                    continue;
                }
                Inet4Address broadcast = diaChi.getBroadcast() instanceof Inet4Address b ? b : null;
                if (multicast || broadcast != null) {
                    mang.add(new Mang(giaoDien, ipv4, broadcast));
                }
            }
        }
        mang.sort(Comparator.comparing(Mang::toString, String.CASE_INSENSITIVE_ORDER));
        return List.copyOf(mang);
    }

    public static UdpLan mo(CheDo cheDo, Mang mang, Consumer<Tin> khiNhan,
                            Consumer<IOException> khiLoi) throws IOException {
        Objects.requireNonNull(cheDo);
        Objects.requireNonNull(mang);
        Objects.requireNonNull(khiNhan);
        Objects.requireNonNull(khiLoi);

        boolean multicast = cheDo == CheDo.MULTICAST;
        NetworkInterface giaoDien = mang.giaoDien();
        InterfaceAddress diaChi = giaoDien.getInterfaceAddresses().stream()
                .filter(entry -> mang.diaChi().equals(entry.getAddress()))
                .findFirst().orElseThrow(() -> new IOException("Địa chỉ IPv4 đã thay đổi. Hãy chọn lại mạng."));
        int prefix = diaChi.getNetworkPrefixLength();
        if (!giaoDien.isUp() || giaoDien.isLoopback() || prefix <= 0 || prefix > Integer.SIZE) {
            throw new IOException("Mạng đã chọn không sẵn sàng.");
        }
        if (multicast && !giaoDien.supportsMulticast()) {
            throw new IOException("Mạng đã chọn không hỗ trợ multicast.");
        }
        if (!multicast && (mang.broadcast() == null || !mang.broadcast().equals(diaChi.getBroadcast()))) {
            throw new IOException("Mạng đã chọn không có địa chỉ IPv4 broadcast.");
        }

        int cong = multicast ? CONG_MULTICAST : CONG_BROADCAST;
        InetSocketAddress dich = new InetSocketAddress(
                multicast ? InetAddress.getByName(DIA_CHI_NHOM) : mang.broadcast(), cong);
        DatagramSocket nhan = multicast ? new MulticastSocket(null) : new DatagramSocket(null);
        DatagramSocket gui = null;
        try {
            nhan.setReuseAddress(true);
            nhan.bind(new InetSocketAddress(cong));
            nhan.setSoTimeout(CHO_NHAN_MILI_GIAY);
            if (multicast) {
                gui = new MulticastSocket(null);
                gui.bind(new InetSocketAddress(mang.diaChi(), 0));
                MulticastSocket guiNhom = (MulticastSocket) gui;
                guiNhom.setNetworkInterface(giaoDien);
                guiNhom.setTimeToLive(1);
                guiNhom.setOption(StandardSocketOptions.IP_MULTICAST_LOOP, true);
                ((MulticastSocket) nhan).joinGroup(dich, giaoDien);
            } else {
                nhan.setBroadcast(true);
                gui = new DatagramSocket(new InetSocketAddress(mang.diaChi(), 0));
                gui.setBroadcast(true);
            }
            UdpLan kenh = new UdpLan(nhan, gui, dich, multicast ? dich : null, mang, prefix, khiNhan, khiLoi);
            Thread luongNhan = new Thread(kenh::nhanTrongNen, "nexus-udp-lan-nhan");
            luongNhan.setDaemon(true);
            luongNhan.start();
            return kenh;
        } catch (IOException | RuntimeException loi) {
            nhan.close();
            if (gui != null) {
                gui.close();
            }
            throw loi;
        }
    }

    public CompletableFuture<Void> gui(String ten, String noiDung) {
        if (daDong.get()) {
            return CompletableFuture.failedFuture(new IOException("Kênh LAN đã đóng."));
        }
        try {
            Gui viec = new Gui(dongGoi(ten, noiDung));
            luongGui.execute(viec);
            return viec.ketQua;
        } catch (IllegalArgumentException loi) {
            return CompletableFuture.failedFuture(loi);
        } catch (RejectedExecutionException loi) {
            return CompletableFuture.failedFuture(new IOException(daDong.get() ?
                    "Kênh LAN đã đóng." : "Đang có nhiều tin chờ. Hãy thử lại.", loi));
        }
    }

    private final class Gui implements Runnable {
        private final byte[] goi;
        private final CompletableFuture<Void> ketQua = new CompletableFuture<>();

        private Gui(byte[] goi) {
            this.goi = goi;
        }

        @Override
        public void run() {
            if (daDong.get()) {
                huy();
                return;
            }
            try {
                socketGui.send(new DatagramPacket(goi, goi.length, dich));
                ketQua.complete(null);
            } catch (IOException loi) {
                ketQua.completeExceptionally(loi);
            }
        }

        private void huy() {
            ketQua.completeExceptionally(new IOException("Kênh LAN đã đóng."));
        }
    }

    private void nhanTrongNen() {
        byte[] boDem = new byte[CO_GOI_TOI_DA + 1];
        DatagramPacket goi = new DatagramPacket(boDem, boDem.length);
        long hetDot = System.nanoTime() + TimeUnit.SECONDS.toNanos(1);
        int soGoi = 0;
        try {
            while (!daDong.get()) {
                long bayGio = System.nanoTime();
                if (bayGio >= hetDot) {
                    hetDot = bayGio + TimeUnit.SECONDS.toNanos(1);
                    soGoi = 0;
                } else if (soGoi >= GOI_MOI_DOT) {
                    // Giữ tải xử lý và số callback hữu hạn, kể cả khi LAN gửi liên tục.
                    TimeUnit.NANOSECONDS.sleep(Math.min(hetDot - bayGio, TimeUnit.MILLISECONDS.toNanos(200)));
                    continue;
                }

                goi.setLength(boDem.length);
                try {
                    socketNhan.receive(goi);
                } catch (SocketTimeoutException tiepTuc) {
                    continue;
                }
                soGoi++;
                if (!daDong.get() && goi.getAddress() instanceof Inet4Address nguoiGui &&
                        (soDiaChi(nguoiGui) & matNa) == diaChiMang) {
                    Tin tin = docGoi(goi);
                    if (tin != null && !daDong.get()) {
                        khiNhan.accept(tin);
                    }
                }
            }
        } catch (InterruptedException loi) {
            Thread.currentThread().interrupt();
        } catch (IOException loi) {
            if (!daDong.get()) {
                khiLoi.accept(loi);
            }
        } finally {
            close();
            if (nhom != null) {
                try {
                    ((MulticastSocket) socketNhan).leaveGroup(nhom, giaoDien);
                } catch (IOException loi) {
                    // Đóng socket cũng hủy đăng ký nhóm khi giao diện mạng đã mất.
                }
            }
            socketNhan.close();
        }
    }

    private static int soDiaChi(Inet4Address diaChi) {
        byte[] bytes = diaChi.getAddress();
        return Byte.toUnsignedInt(bytes[0]) << 24 | Byte.toUnsignedInt(bytes[1]) << 16 |
                Byte.toUnsignedInt(bytes[2]) << 8 | Byte.toUnsignedInt(bytes[3]);
    }

    private static byte[] dongGoi(String ten, String noiDung) {
        ByteBuffer tenBytes = maHoa(ten, MAX_TEN_UTF8, "Tên", false);
        ByteBuffer noiDungBytes = maHoa(noiDung, MAX_NOI_DUNG_UTF8, "Tin nhắn", true);
        return ByteBuffer.allocate(CO_HEADER + tenBytes.remaining() + noiDungBytes.remaining())
                .putInt(DAU_GOI)
                .putShort((short) tenBytes.remaining())
                .putShort((short) noiDungBytes.remaining())
                .put(tenBytes)
                .put(noiDungBytes)
                .array();
    }

    private static ByteBuffer maHoa(String giaTri, int toiDa, String nhan, boolean choXuongDong) {
        String chu = giaTri == null ? "" : giaTri.strip();
        if (chu.length() > toiDa || !hopLe(chu, choXuongDong)) {
            throw new IllegalArgumentException(nhan + " cần nội dung hợp lệ, tối đa " + toiDa + " byte UTF-8.");
        }
        try {
            ByteBuffer bytes = StandardCharsets.UTF_8.newEncoder().encode(CharBuffer.wrap(chu));
            if (bytes.remaining() > toiDa) {
                throw new IllegalArgumentException(nhan + " vượt quá " + toiDa + " byte UTF-8.");
            }
            return bytes;
        } catch (CharacterCodingException loi) {
            throw new IllegalArgumentException(nhan + " chứa ký tự không hợp lệ.", loi);
        }
    }

    private static boolean hopLe(String chu, boolean choXuongDong) {
        return !chu.isBlank() && chu.codePoints().noneMatch(kyTu ->
                Character.isISOControl(kyTu) && !(choXuongDong && (kyTu == '\n' || kyTu == '\t')));
    }

    private static Tin docGoi(DatagramPacket goi) {
        int co = goi.getLength();
        if (co < CO_HEADER || co > CO_GOI_TOI_DA) {
            return null;
        }
        ByteBuffer bytes = ByteBuffer.wrap(goi.getData(), goi.getOffset(), co);
        if (bytes.getInt() != DAU_GOI) {
            return null;
        }
        int coTen = Short.toUnsignedInt(bytes.getShort());
        int coNoiDung = Short.toUnsignedInt(bytes.getShort());
        if (coTen < 1 || coTen > MAX_TEN_UTF8 || coNoiDung < 1 || coNoiDung > MAX_NOI_DUNG_UTF8 ||
                bytes.remaining() != coTen + coNoiDung) {
            return null;
        }
        try {
            String ten = StandardCharsets.UTF_8.newDecoder().decode(bytes.slice(bytes.position(), coTen)).toString();
            bytes.position(bytes.position() + coTen);
            String noiDung = StandardCharsets.UTF_8.newDecoder().decode(bytes).toString();
            return hopLe(ten, false) && hopLe(noiDung, true) ? new Tin(ten, noiDung) : null;
        } catch (CharacterCodingException loi) {
            return null;
        }
    }

    @Override
    public void close() {
        if (!daDong.compareAndSet(false, true)) {
            return;
        }
        socketGui.close();
        for (Runnable viec : luongGui.shutdownNow()) {
            ((Gui) viec).huy();
        }
        // Luồng nhận tự rời nhóm và đóng socket sau tối đa một lần chờ nhận.
    }
}