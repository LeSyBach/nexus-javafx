package giaothuc;

import java.net.DatagramPacket;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.NetworkInterface;
import java.net.SocketException;
import java.net.UnknownHostException;
import java.nio.ByteBuffer;

/** Tín hiệu cập nhật lịch sử. Phòng chung có nhomId bằng 0. */
public record TinHieuLan(long nhomId, long tinId) {
    public static final int CONG_CHUNG = 4041;
    public static final int CONG_NHOM = 4042;
    public static final int KICH_THUOC = Integer.BYTES + 2 * Long.BYTES;
    private static final int DAU_GOI = 0x4e584c32; // NXL2

    public record DauTcp(InetAddress cucBo, InetAddress doiPhuong) {
    }

    public record MangLan(Inet4Address cucBo, NetworkInterface card, Inet4Address broadcast) {
    }

    public byte[] ghi() {
        return ByteBuffer.allocate(KICH_THUOC).putInt(DAU_GOI).putLong(nhomId).putLong(tinId).array();
    }

    public static TinHieuLan doc(DatagramPacket goi) {
        if (goi.getLength() != KICH_THUOC) {
            return null;
        }
        ByteBuffer doc = ByteBuffer.wrap(goi.getData(), goi.getOffset(), goi.getLength());
        if (doc.getInt() != DAU_GOI) {
            return null;
        }
        long nhom = doc.getLong();
        long tin = doc.getLong();
        return nhom >= 0 && tin > 0 ? new TinHieuLan(nhom, tin) : null;
    }

    public static InetSocketAddress diaChiNhom(long nhomId) throws UnknownHostException {
        int ma = Long.hashCode(nhomId);
        byte[] diaChi = {(byte) 239, (byte) 192, (byte) (ma >>> 8), (byte) ma};
        return new InetSocketAddress(InetAddress.getByAddress(diaChi), CONG_NHOM);
    }

    public static MangLan timMang(DauTcp tcp) throws SocketException {
        if (!(tcp.cucBo() instanceof Inet4Address local) ||
                !(tcp.doiPhuong() instanceof Inet4Address peer) || local.isLoopbackAddress()) {
            return null;
        }
        NetworkInterface card = NetworkInterface.getByInetAddress(local);
        if (card == null || !card.isUp()) {
            return null;
        }
        for (var diaChi : card.getInterfaceAddresses()) {
            int prefix = diaChi.getNetworkPrefixLength();
            if (local.equals(diaChi.getAddress()) && prefix > 0 && prefix < 32 &&
                    (soIPv4(local) >>> (32 - prefix)) == (soIPv4(peer) >>> (32 - prefix)) &&
                    diaChi.getBroadcast() instanceof Inet4Address broadcast) {
                return new MangLan(local, card, broadcast);
            }
        }
        return null;
    }

    private static int soIPv4(Inet4Address diaChi) {
        return ByteBuffer.wrap(diaChi.getAddress()).getInt();
    }
}
