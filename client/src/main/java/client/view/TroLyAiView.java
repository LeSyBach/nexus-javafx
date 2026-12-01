package client.view;

import com.google.gson.JsonObject;
import javafx.application.Platform;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;

import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.function.Supplier;

final class TroLyAiView {
    private TroLyAiView() {
    }

    static void mo(Node neo, boolean goiY, Supplier<CompletableFuture<JsonObject>> yeuCau, Consumer<String> chon) {
        String tieuDe = goiY ? "Gợi ý trả lời" : "Tóm tắt hội thoại";
        Label thongTin = DoHoaView.nhan("Tạo kết quả bằng cách gửi các tin nhắn chữ gần đây tới OpenRouter.",
                "moTaHoiThoai");
        thongTin.setWrapText(true);
        Label loi = DoHoaView.nhan("", "loiChat");
        loi.setWrapText(true);
        VBox ketQua = new VBox(10);
        ScrollPane cuon = new ScrollPane(ketQua);
        cuon.setFitToWidth(true);
        cuon.setMaxHeight(300);
        cuon.setPrefHeight(200);
        cuon.setVisible(false);
        cuon.managedProperty().bind(cuon.visibleProperty());
        Button tao = DoHoaView.nut(goiY ? "Tạo gợi ý" : "Tạo tóm tắt", "nutHoSoChinh");
        Button dong = DoHoaView.nut("Đóng", "nutHoSoPhu");
        VBox trang = new VBox(14, DoHoaView.nhan(tieuDe, "tieuDeXacNhanNoi"),
                thongTin, loi, cuon, new HBox(10, tao, dong));
        trang.getStyleClass().addAll("trangHoSo", "theXacNhanNoi");
        trang.setPrefWidth(460);
        Runnable tat = ThongBaoNoiView.mo(neo, trang, () -> true);
        dong.setOnAction(e -> tat.run());
        tao.setOnAction(e -> {
            tao.setDisable(true);
            loi.setText("Đang xử lý…");
            yeuCau.get().whenCompleteAsync((tra, sai) -> {
                if (trang.getScene() == null) return;
                tao.setDisable(false);
                if (sai != null) {
                    loi.setText(DoHoaView.thongBao(sai));
                    return;
                }
                loi.setText("");
                ketQua.getChildren().clear();
                for (var muc : tra.getAsJsonArray("ketQua")) {
                    String chu = muc.getAsString();
                    if (goiY) {
                        Button nut = DoHoaView.nut(chu, "nutHoSoPhu");
                        nut.setWrapText(true);
                        nut.setMaxWidth(Double.MAX_VALUE);
                        nut.setOnAction(chonTin -> {
                            tat.run();
                            chon.accept(chu);
                        });
                        ketQua.getChildren().add(nut);
                    } else {
                        Label dongTomTat = DoHoaView.nhan("• " + chu, "giaTriHoSo");
                        dongTomTat.setWrapText(true);
                        ketQua.getChildren().add(dongTomTat);
                    }
                }
                cuon.setVisible(true);
            }, Platform::runLater);
        });
    }
}
