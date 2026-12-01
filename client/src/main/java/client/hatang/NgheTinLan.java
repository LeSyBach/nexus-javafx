package client.hatang;

import giaothuc.TinHieuLan;
import giaothuc.TinHieuLan.DauTcp;
import giaothuc.TinHieuLan.MangLan;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetSocketAddress;
import java.net.MulticastSocket;
import java.net.SocketTimeoutException;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/** Nghe tín hiệu của phòng đang mở trên giao diện. */
public final class NgheTinLan implements AutoCloseable {
    private final Thread luong;
    private volatile long phong = -1;

    public NgheTinLan(DauTcp tcp, Consumer<TinHieuLan> khiNhan) {
        luong = new Thread(() -> nghe(tcp, khiNhan), "nexus-lan-nghe");
        luong.setDaemon(true);
        luong.start();
    }

    public void chonPhong(long nhomId) {
        phong = nhomId;
    }

    private void nghe(DauTcp tcp, Consumer<TinHieuLan> khiNhan) {
        try {
            MangLan mang = TinHieuLan.timMang(tcp);
            if (mang == null) {
                return;
            }
            while (!Thread.currentThread().isInterrupted()) {
                long dangNghe = phong;
                if (dangNghe < 0) {
                    Thread.sleep(200);
                } else {
                    try {
                        nghePhong(tcp, mang, dangNghe, khiNhan);
                    } catch (IOException loi) {
                        Thread.sleep(1_000);
                    }
                }
            }
        } catch (InterruptedException loi) {
            Thread.currentThread().interrupt();
        } catch (IOException loi) {
            // TCP tiếp tục đồng bộ hội thoại nếu UDP không mở được.
        }
    }

    private void nghePhong(DauTcp tcp, MangLan mang, long dangNghe,
                           Consumer<TinHieuLan> khiNhan) throws IOException {
        InetSocketAddress nhom = dangNghe == 0 ? null : TinHieuLan.diaChiNhom(dangNghe);
        try (DatagramSocket socket = nhom == null ? new DatagramSocket(null) : new MulticastSocket(null)) {
            socket.setReuseAddress(true);
            socket.bind(new InetSocketAddress(nhom == null ? TinHieuLan.CONG_CHUNG : TinHieuLan.CONG_NHOM));
            socket.setSoTimeout(200);
            if (nhom != null) {
                ((MulticastSocket) socket).joinGroup(nhom, mang.card());
            }
            try {
                nhan(socket, tcp, dangNghe, khiNhan);
            } finally {
                if (nhom != null) {
                    ((MulticastSocket) socket).leaveGroup(nhom, mang.card());
                }
            }
        }
    }

    private void nhan(DatagramSocket socket, DauTcp tcp, long dangNghe,
                      Consumer<TinHieuLan> khiNhan) throws IOException {
        byte[] duLieu = new byte[TinHieuLan.KICH_THUOC + 1];
        DatagramPacket goi = new DatagramPacket(duLieu, duLieu.length);
        long lanTiep = System.nanoTime();
        while (phong == dangNghe && !Thread.currentThread().isInterrupted()) {
            goi.setLength(duLieu.length);
            try {
                socket.receive(goi);
            } catch (SocketTimeoutException loi) {
                continue;
            }
            long bayGio = System.nanoTime();
            if (bayGio < lanTiep || !tcp.doiPhuong().equals(goi.getAddress())) {
                continue;
            }
            TinHieuLan tin = TinHieuLan.doc(goi);
            if (tin != null && tin.nhomId() == dangNghe && phong == dangNghe) {
                lanTiep = bayGio + TimeUnit.MILLISECONDS.toNanos(500);
                khiNhan.accept(tin);
            }
        }
    }

    @Override
    public void close() {
        luong.interrupt();
    }
}
