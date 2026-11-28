package client.controller;

import client.hatang.UdpLan;
import client.hatang.UdpLan.CheDo;
import client.hatang.UdpLan.Mang;
import client.hatang.UdpLan.Tin;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.Executor;
import java.util.function.BiConsumer;

/** Quản lý phiên chat LAN và chuyển các lô tin nhận được tới luồng giao diện. */
public final class ChatLanController {
    private static final int SO_TIN_CHO = 150;
    private final Executor luongGiaoDien;

    public ChatLanController(Executor luongGiaoDien) {
        this.luongGiaoDien = luongGiaoDien;
    }

    public CompletableFuture<List<Mang>> quetMang() {
        return CompletableFuture.supplyAsync(() -> {
            try {
                return UdpLan.cacMang();
            } catch (IOException loi) {
                throw new CompletionException(loi);
            }
        });
    }

    public Phien mo(CheDo cheDo, Mang mang, BiConsumer<Phien, List<Tin>> khiNhan,
                    BiConsumer<Phien, IOException> khiLoi) {
        Phien phien = new Phien(khiNhan, khiLoi);
        CompletableFuture.runAsync(() -> phien.moKenh(cheDo, mang));
        return phien;
    }

    private static String tenHopLe(String ten) {
        String tenGui = ten.strip();
        if (tenGui.isEmpty()) {
            return "NEXUS";
        }
        while (tenGui.getBytes(StandardCharsets.UTF_8).length > UdpLan.MAX_TEN_UTF8) {
            tenGui = tenGui.substring(0, tenGui.offsetByCodePoints(tenGui.length(), -1));
        }
        return tenGui;
    }

    public final class Phien implements AutoCloseable {
        private final BiConsumer<Phien, List<Tin>> khiNhan;
        private final BiConsumer<Phien, IOException> khiLoi;
        private final CompletableFuture<Void> sanSang = new CompletableFuture<>();
        private final ArrayDeque<Tin> cho = new ArrayDeque<>();
        private UdpLan kenh;
        private boolean daDung;

        private Phien(BiConsumer<Phien, List<Tin>> khiNhan, BiConsumer<Phien, IOException> khiLoi) {
            this.khiNhan = khiNhan;
            this.khiLoi = khiLoi;
        }

        private void moKenh(CheDo cheDo, Mang mang) {
            if (sanSang.isCancelled()) {
                return;
            }
            try {
                UdpLan moi = UdpLan.mo(cheDo, mang, this::nhan,
                        sai -> luongGiaoDien.execute(() -> khiLoi.accept(this, sai)));
                synchronized (this) {
                    if (daDung) {
                        moi.close();
                        return;
                    }
                    kenh = moi;
                }
                sanSang.complete(null);
            } catch (IOException | RuntimeException sai) {
                sanSang.completeExceptionally(sai);
            }
        }

        public CompletableFuture<Void> sanSang() {
            return sanSang;
        }

        public synchronized CompletableFuture<Void> gui(String ten, String noiDung) {
            if (kenh == null || daDung) {
                return CompletableFuture.failedFuture(new IOException("Kênh LAN chưa sẵn sàng."));
            }
            return kenh.gui(tenHopLe(ten), noiDung);
        }

        private synchronized void nhan(Tin tin) {
            if (daDung) {
                return;
            }
            boolean canChuyenTin = cho.isEmpty();
            if (cho.size() >= SO_TIN_CHO) {
                cho.removeFirst();
            }
            cho.addLast(tin);
            if (canChuyenTin) {
                luongGiaoDien.execute(() -> khiNhan.accept(this, layTinCho()));
            }
        }

        private synchronized List<Tin> layTinCho() {
            List<Tin> tin = List.copyOf(cho);
            cho.clear();
            return tin;
        }

        @Override
        public synchronized void close() {
            if (daDung) {
                return;
            }
            daDung = true;
            cho.clear();
            sanSang.cancel(false);
            if (kenh != null) {
                kenh.close();
            }
        }
    }
}
