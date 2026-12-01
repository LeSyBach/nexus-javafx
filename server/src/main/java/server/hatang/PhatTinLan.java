package server.hatang;

import giaothuc.TinHieuLan;
import giaothuc.TinHieuLan.DauTcp;
import giaothuc.TinHieuLan.MangLan;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.MulticastSocket;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/** Phát tín hiệu UDP sau khi máy chủ đã lưu tin. */
public final class PhatTinLan implements AutoCloseable {
    private final ThreadPoolExecutor nen = new ThreadPoolExecutor(
            1, 1, 15, TimeUnit.SECONDS, new ArrayBlockingQueue<>(64), viec -> {
        Thread thread = new Thread(viec, "nexus-lan-phat");
        thread.setDaemon(true);
        return thread;
    }, new ThreadPoolExecutor.DiscardPolicy());

    public void phat(TinHieuLan tin, Set<DauTcp> cacKetNoi) {
        if (!cacKetNoi.isEmpty()) {
            nen.execute(() -> gui(tin, cacKetNoi));
        }
    }

    private void gui(TinHieuLan tin, Set<DauTcp> cacKetNoi) {
        byte[] duLieu = tin.ghi();
        Set<InetAddress> daChon = new HashSet<>();
        for (DauTcp tcp : cacKetNoi) {
            try {
                MangLan mang = TinHieuLan.timMang(tcp);
                if (mang == null || !daChon.add(mang.cucBo())) {
                    continue;
                }
                var local = new InetSocketAddress(mang.cucBo(), 0);
                if (tin.nhomId() == 0) {
                    try (DatagramSocket socket = new DatagramSocket(local)) {
                        socket.setBroadcast(true);
                        var dich = new InetSocketAddress(mang.broadcast(), TinHieuLan.CONG_CHUNG);
                        socket.send(new DatagramPacket(duLieu, duLieu.length, dich));
                    }
                } else if (mang.card().supportsMulticast()) {
                    try (MulticastSocket socket = new MulticastSocket(local)) {
                        socket.setNetworkInterface(mang.card());
                        socket.setTimeToLive(1);
                        socket.send(new DatagramPacket(duLieu, duLieu.length, TinHieuLan.diaChiNhom(tin.nhomId())));
                    }
                }
            } catch (IOException loi) {
                // Sự kiện TCP vẫn được gửi nếu card mạng hoặc UDP tạm thời không dùng được.
            }
        }
    }

    @Override
    public void close() {
        nen.shutdownNow();
    }
}
