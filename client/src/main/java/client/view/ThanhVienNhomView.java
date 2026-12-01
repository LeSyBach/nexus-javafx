package client.view;

import client.controller.NhomController;
import com.google.gson.JsonObject;
import giaothuc.DuLieu;
import javafx.application.Platform;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ListView;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;

import java.util.Collection;
import java.util.HashSet;
import java.util.Set;
import java.util.function.Supplier;

final class ThanhVienNhomView extends VBox {
    private final NhomController dieuKhien;
    private final String nhom, toi;
    private final Supplier<Collection<JsonObject>> banBe;
    private final ListView<ThanhVien> thanhVien = new ListView<>();
    private final ComboBox<ThanhVien> chonBan = new ComboBox<>();
    private final Button them = DoHoaView.nut("Thêm vào nhóm", "nutHoSoChinh");
    private final Button xoa = DoHoaView.nut("Xóa khỏi nhóm", "nutHoSoPhu");
    private final Button roi = DoHoaView.nut("Rời nhóm", "nutHoSoPhu");
    private final Button dong = DoHoaView.nut("Đóng", "nutHoSoPhu");
    private final Label trangThai = DoHoaView.nhan("", "loiChat");
    private final VBox xacNhan = new VBox(8);
    private boolean dangCho;
    private boolean chuNhom;
    private Runnable tat;

    private record ThanhVien(String id, String ten, boolean chu) {
        @Override
        public String toString() {
            return chu ? ten + " · Chủ nhóm" : ten;
        }
    }

    static void mo(Node neo, NhomController dieuKhien, String nhom, String toi,
                   Supplier<Collection<JsonObject>> banBe) {
        ThanhVienNhomView view = new ThanhVienNhomView(dieuKhien, nhom, toi, banBe);
        view.tat = ThongBaoNoiView.mo(neo, view, () -> !view.dangCho);
        view.tai();
    }

    private ThanhVienNhomView(NhomController dieuKhien, String nhom, String toi,
                              Supplier<Collection<JsonObject>> banBe) {
        super(12);
        this.dieuKhien = dieuKhien;
        this.nhom = nhom;
        this.toi = toi;
        this.banBe = banBe;
        getStyleClass().addAll("trangHoSo", "theXacNhanNoi");
        setPrefWidth(500);
        thanhVien.setPrefHeight(205);
        chonBan.setPromptText("Chọn bạn bè");
        trangThai.setWrapText(true);
        them.setOnAction(e -> thayDoi("them", chonBan.getValue().id()));
        xoa.setOnAction(e -> {
            ThanhVien chon = thanhVien.getSelectionModel().getSelectedItem();
            hoiXacNhan("Xóa " + chon.ten() + " khỏi nhóm?", "Xóa khỏi nhóm", () -> thayDoi("xoa", chon.id()));
        });
        roi.setOnAction(e -> hoiXacNhan("Bạn muốn rời nhóm này?", "Rời nhóm", () -> thayDoi("roi", null)));
        dong.setOnAction(e -> tat.run());
        xacNhan.setVisible(false);
        xacNhan.managedProperty().bind(xacNhan.visibleProperty());
        chonBan.valueProperty().addListener((o, cu, moi) -> capNhatNut());
        thanhVien.getSelectionModel().selectedItemProperty().addListener((o, cu, moi) -> capNhatNut());
        getChildren().addAll(DoHoaView.nhan("Thành viên nhóm", "tieuDeXacNhanNoi"), thanhVien,
                new HBox(10, chonBan, them), new HBox(10, xoa, roi, dong), xacNhan, trangThai);
    }

    private void tai() {
        dangCho = true;
        capNhatNut();
        dieuKhien.thanhVien(nhom).whenCompleteAsync((tra, sai) -> {
            dangCho = false;
            if (getScene() == null) return;
            if (sai != null) {
                chuNhom = false;
                thanhVien.getItems().clear();
                chonBan.getItems().clear();
                trangThai.setText(DoHoaView.thongBao(sai));
                capNhatNut();
                return;
            }
            trangThai.setText("");
            thanhVien.getItems().setAll(tra.getAsJsonArray("thanhVien").asList().stream()
                    .map(p -> doc(p.getAsJsonObject())).toList());
            Set<String> dangCo = new HashSet<>();
            thanhVien.getItems().forEach(p -> dangCo.add(p.id()));
            chuNhom = thanhVien.getItems().stream().anyMatch(p -> p.chu() && p.id().equals(toi));
            chonBan.getItems().setAll(banBe.get().stream().map(ThanhVienNhomView::doc)
                    .filter(p -> !dangCo.contains(p.id()))
                    .sorted((a, b) -> a.ten().compareToIgnoreCase(b.ten())).toList());
            capNhatNut();
        }, Platform::runLater);
    }

    private static ThanhVien doc(JsonObject duLieu) {
        return new ThanhVien(DuLieu.chu(duLieu, "id"), DuLieu.chu(duLieu, "tenHienThi"),
                duLieu.has("chuNhom") && duLieu.get("chuNhom").getAsBoolean());
    }

    private void hoiXacNhan(String chu, String nhan, Runnable dongY) {
        Button xacNhanNut = DoHoaView.nut(nhan, "nutHoSoChinh");
        Button huy = DoHoaView.nut("Hủy", "nutHoSoPhu");
        xacNhan.getChildren().setAll(DoHoaView.nhan(chu, "giaTriHoSo"), new HBox(10, xacNhanNut, huy));
        xacNhan.setVisible(true);
        capNhatNut();
        huy.setOnAction(e -> {
            xacNhan.setVisible(false);
            capNhatNut();
        });
        xacNhanNut.setOnAction(e -> {
            xacNhan.setVisible(false);
            dongY.run();
        });
    }

    private void thayDoi(String thaoTac, String nguoi) {
        dangCho = true;
        capNhatNut();
        dieuKhien.doiThanhVien(nhom, thaoTac, nguoi).whenCompleteAsync((tra, sai) -> {
            dangCho = false;
            if (getScene() == null) return;
            if (sai != null) {
                trangThai.setText(DoHoaView.thongBao(sai));
                capNhatNut();
            } else if (thaoTac.equals("roi")) {
                tat.run();
            } else {
                tai();
            }
        }, Platform::runLater);
    }

    private void capNhatNut() {
        boolean khoa = dangCho || xacNhan.isVisible();
        ThanhVien daChon = thanhVien.getSelectionModel().getSelectedItem();
        chonBan.setDisable(khoa || !chuNhom);
        them.setDisable(khoa || !chuNhom || chonBan.getValue() == null);
        xoa.setDisable(khoa || !chuNhom || daChon == null || daChon.chu());
        roi.setDisable(khoa || thanhVien.getItems().isEmpty());
        dong.setDisable(dangCho);
    }
}
