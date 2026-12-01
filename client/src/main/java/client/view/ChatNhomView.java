package client.view;

import client.controller.NhomController;
import client.controller.AnhTinNhanController;
import client.controller.HoiThoaiController;
import client.hatang.KenhTCP;
import client.hatang.TruyenTepTCP;

import com.google.gson.*;
import giaothuc.DuLieu;
import javafx.application.Platform;
import javafx.beans.value.ObservableBooleanValue;
import javafx.geometry.*;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.input.KeyCode;
import javafx.scene.layout.*;
import javafx.stage.FileChooser;

import java.nio.file.Path;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.function.Supplier;

final class ChatNhomView extends BorderPane {
    private final NhomController dieuKhien;
    private final HoiThoaiController dieuKhienChat;
    private final AnhTinNhanController dieuKhienAnh;
    private final String id, toi;
    private final Label demThanhVien = DoHoaView.nhan("", "moTaHoiThoai");
    private final Label tenTep = DoHoaView.nhan("", "tenTepChon");
    private final HBox xemTep = new HBox(8);
    private Path tepChon;
    private final VBox cacTin = new VBox(12);
    private final ScrollPane cuon = new ScrollPane(cacTin);
    private final TreeMap<Long, Node> daVe = new TreeMap<>();
    private final Button tinCu = DoHoaView.nut("Xem tin nhắn trước", "nutTaiTinCu");
    private final Button veCuoi = DoHoaView.nut("", "nutVeCuoi");
    private final Button gui = DoHoaView.nut("", "nutGui");
    private final TextArea noiDung = new TextArea();
    private final Label loi = DoHoaView.nhan("", "loiChat");
    private final Label trong = DoHoaView.nhan("Chưa có tin nhắn trong nhóm.", "giaTriHoSo");
    private boolean dangGui, dangTai;
    private boolean dangDongBoLan;
    private final GhiAmView ghiAm = new GhiAmView(tep -> guiTep(tep, true));

    ChatNhomView(KenhTCP kenh, HoiThoaiController dieuKhienChat, JsonObject nhom, String toi,
                 Supplier<Collection<JsonObject>> banBe, ObservableBooleanValue dangGoi) {
        dieuKhien = new NhomController(kenh);
        this.dieuKhienChat = dieuKhienChat;
        this.toi = toi;
        id = DuLieu.chu(nhom, "id");
        dieuKhienAnh = new AnhTinNhanController(kenh, Platform::runLater, id);
        setId("chatNhom");
        getStyleClass().add("vungChat");
        String ten = DuLieu.chu(nhom, "tenHienThi");
        capNhatNhom(nhom);
        VBox danhTinh = new VBox(5, DoHoaView.nhan(ten, "tenHoiThoai"), demThanhVien);
        StackPane avatar = new StackPane(BieuTuongView.banBe());
        Region khoang = new Region();
        HBox.setHgrow(khoang, Priority.ALWAYS);
        Button thanhVien = DoHoaView.nut("Thành viên", "nutHoSoPhu");
        thanhVien.setOnAction(e -> ThanhVienNhomView.mo(thanhVien, dieuKhien, id, toi, banBe));
        Button tomTat = DoHoaView.nut("Tóm tắt", "nutHoSoPhu");
        tomTat.setOnAction(e -> TroLyAiView.mo(tomTat, false, () -> dieuKhienChat.hoiAi("tomTat", null, id), chu -> {}));
        HBox dau = new HBox(12, avatar, danhTinh, khoang, thanhVien, tomTat);
        if (nhom.has("coAnh") && nhom.get("coAnh").getAsBoolean()) {
            dieuKhien.anh(id).thenAccept(tra -> Platform.runLater(() -> {
                String anh = DuLieu.chu(tra, "anhDaiDien");
                if (!anh.isEmpty()) {
                    avatar.getChildren().setAll(DoHoaView.anhHoSo(
                            DuLieu.tao("id", id, "tenHienThi", ten, "anhDaiDien", anh), 44));
                }
            }));
        }
        dau.setAlignment(Pos.CENTER_LEFT);
        dau.getStyleClass().add("dauHoiThoai");
        setTop(dau);

        cacTin.getStyleClass().add("cacTinNhan");
        cacTin.getChildren().addAll(tinCu, trong);
        tinCu.setVisible(false);
        tinCu.managedProperty().bind(tinCu.visibleProperty());
        tinCu.setOnAction(e -> tai(true));
        trong.managedProperty().bind(trong.visibleProperty());
        cuon.setFitToWidth(true);
        cuon.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        cuon.getStyleClass().add("lichSuChat");
        cuon.setId("lichSuNhom");
        veCuoi.setGraphic(BieuTuongView.xuongCuoi());
        veCuoi.setAccessibleText("Về tin nhắn mới nhất");
        veCuoi.setOnAction(e -> xuongCuoi());
        veCuoi.setVisible(false);
        cuon.vvalueProperty().addListener((o, cu, moi) -> veCuoi.setVisible(!oCuoi()));
        StackPane lichSu = new StackPane(cuon, veCuoi);
        StackPane.setAlignment(veCuoi, Pos.BOTTOM_RIGHT);
        StackPane.setMargin(veCuoi, new Insets(14));
        setCenter(lichSu);

        noiDung.setId("noiDungNhom");
        noiDung.setPromptText("Viết tin nhắn nhóm…");
        noiDung.setWrapText(true);
        noiDung.setPrefRowCount(2);
        noiDung.getStyleClass().add("oSoanTin");
        HBox.setHgrow(noiDung, Priority.ALWAYS);
        noiDung.setTextFormatter(
                new TextFormatter<String>(doi -> doi.getControlNewText().length() <= 4000 ? doi : null));
        noiDung.textProperty().addListener((o, cu, moi) -> capNhatNut());
        noiDung.addEventFilter(javafx.scene.input.KeyEvent.KEY_PRESSED, e -> {
            if (e.getCode() == KeyCode.ENTER && !e.isShiftDown()) {
                e.consume();
                guiTin();
            }
        });
        gui.setId("guiTinNhom");
        gui.getStyleClass().add("nutIconSoan");
        gui.setGraphic(BieuTuongView.gui());
        gui.setAccessibleText("Gửi tin nhắn nhóm");
        gui.setOnAction(e -> guiTin());
        capNhatNut();
        Button tep = nutSoan("Đính kèm tệp", BieuTuongView.kepGiay(), () -> chonTep(false));
        Button anh = nutSoan("Gửi ảnh", BieuTuongView.anh(), () -> chonTep(true));
        Button micro = nutSoan("Ghi âm tin nhắn", BieuTuongView.micro(false), ghiAm::batDau);
        micro.disableProperty().bind(dangGoi);
        Button goiY = DoHoaView.nut("Gợi ý", "nutHoSoPhu");
        goiY.setAccessibleText("Gợi ý trả lời");
        goiY.setOnAction(e -> TroLyAiView.mo(goiY, true, () -> dieuKhienChat.hoiAi("goiY", null, id), chu -> {
            if (getScene() != null) {
                noiDung.insertText(noiDung.getCaretPosition(), chu);
                noiDung.requestFocus();
            }
        }));
        Button boTep = DoHoaView.nut("Bỏ tệp", "nutDinhKem");
        boTep.setOnAction(e -> {
            tepChon = null;
            capNhatTepChon();
        });
        xemTep.getChildren().addAll(tenTep, boTep);
        xemTep.setAlignment(Pos.CENTER_LEFT);
        xemTep.managedProperty().bind(xemTep.visibleProperty());
        xemTep.setVisible(false);
        HBox hang = new HBox(8, tep, anh, micro, goiY, noiDung, gui);
        hang.setAlignment(Pos.CENTER);
        loi.setWrapText(true);
        loi.visibleProperty().bind(loi.textProperty().isNotEmpty());
        loi.managedProperty().bind(loi.visibleProperty());
        VBox khungSoan = new VBox(6, xemTep, ghiAm, hang);
        khungSoan.getStyleClass().add("khungSoan");
        VBox soan = new VBox(8, loi, khungSoan);
        soan.getStyleClass().add("vungSoan");
        setBottom(soan);
        sceneProperty().addListener((giaTri, cu, moi) -> {
            if (cu != null && moi == null) {
                Platform.runLater(() -> {
                    if (getScene() == null) dieuKhienAnh.dong();
                });
            }
        });
        tai(false);
    }

    void capNhatNhom(JsonObject nhom) {
        demThanhVien.setText(nhom.get("soThanhVien").getAsInt() + " thành viên");
    }

    void dungGhiAmNeuDangThu() {
        if (ghiAm.dangGhi()) ghiAm.huy();
    }

    String id() {
        return id;
    }

    void nhan(JsonObject tin) {
        boolean oCuoi = oCuoi();
        them(tin);
        if (oCuoi) {
            xuongCuoi();
        } else {
            veCuoi.setVisible(true);
        }
    }

    void capNhatTinLan(long maTin) {
        if (dangDongBoLan || dangTai || !daVe.isEmpty() && daVe.lastKey() >= maTin) {
            return;
        }
        dangDongBoLan = true;
        dieuKhien.lichSu(id, null).whenComplete((tra, sai) -> Platform.runLater(() -> {
            dangDongBoLan = false;
            if (sai != null || getScene() == null) {
                return;
            }
            long moc = daVe.isEmpty() ? 0 : daVe.lastKey();
            boolean coTinMoi = false;
            boolean oCuoi = oCuoi();
            for (JsonElement phanTu : tra.getAsJsonArray("tinNhan")) {
                JsonObject tin = phanTu.getAsJsonObject();
                if (Long.parseLong(DuLieu.chu(tin, "id")) > moc) {
                    them(tin);
                    coTinMoi = true;
                }
            }
            if (coTinMoi) {
                if (oCuoi) {
                    xuongCuoi();
                } else {
                    veCuoi.setVisible(true);
                }
            }
        }));
    }

    private void tai(boolean cu) {
        if (dangTai) {
            return;
        }
        dangTai = true;
        tinCu.setDisable(true);
        String truoc = cu && !daVe.isEmpty() ? Long.toString(daVe.firstKey()) : null;
        double caoCu = cacTin.getHeight(), viTri = cuon.getVvalue();
        dieuKhien.lichSu(id, truoc)
                .whenComplete((tra, sai) -> Platform.runLater(() -> {
                    dangTai = false;
                    tinCu.setDisable(false);
                    if (sai != null) {
                        loi.setText(DoHoaView.thongBao(sai));
                        tinCu.setText("Thử tải lại");
                        tinCu.setVisible(true);
                        return;
                    }
                    loi.setText("");
                    tinCu.setText("Xem tin nhắn trước");
                    tra.getAsJsonArray("tinNhan").forEach(p -> them(p.getAsJsonObject()));
                    tinCu.setVisible(tra.get("coTinCu").getAsBoolean());
                    if (!cu) {
                        xuongCuoi();
                    } else {
                        Platform.runLater(() -> {
                            layout();
                            double khung = cuon.getViewportBounds().getHeight(), moi =
                                    cacTin.getHeight() - khung;
                            if (moi > 0) {
                                cuon.setVvalue(Math.min(1,
                                        (viTri * Math.max(0, caoCu - khung) + cacTin.getHeight() - caoCu) /
                                                moi));
                            }
                        });
                    }
                }));
    }

    private void them(JsonObject tin) {
        long ma = Long.parseLong(DuLieu.chu(tin, "id"));
        if (daVe.containsKey(ma)) {
            return;
        }
        boolean minh = toi.equals(DuLieu.chu(tin, "nguoiGuiId"));
        Node chu;
        if (tin.has("tep")) {
            TheTepView the = new TheTepView(tin, dieuKhienAnh, tinId -> dieuKhienChat.taiThoaiNhom(tinId, id));
            MenuItem taiTep = new MenuItem("Tải xuống");
            taiTep.setOnAction(e -> taiTep(tin));
            ContextMenu menu = new ContextMenu(taiTep);
            the.setOnContextMenuRequested(e -> menu.show(the, e.getScreenX(), e.getScreenY()));
            if ("tep".equals(DuLieu.chu(tin.getAsJsonObject("tep"), "loaiTep"))) {
                Button tai = DoHoaView.nut("Tải xuống", "nutTep");
                tai.setOnAction(e -> taiTep(tin));
                the.getChildren().add(tai);
            }
            chu = the;
        } else {
            chu = NoiDungTinView.tao(DuLieu.chu(tin, "noiDung"), minh ? "bongTinMinh" : "bongTinBan", 450, true);
        }
        String gio = DateTimeFormatter.ofPattern("HH:mm").withZone(ZoneId.systemDefault())
                .format(Instant.parse(DuLieu.chu(tin, "taoLuc")));
        Label moc =
                DoHoaView.nhan((minh ? "Bạn" : DuLieu.chu(tin, "tenNguoiGui")) + " · " + gio, "mocGio");
        VBox bong = new VBox(5, chu, moc);
        bong.setAlignment(minh ? Pos.CENTER_RIGHT : Pos.CENTER_LEFT);
        bong.setFillWidth(false);
        HBox hang = new HBox(bong);
        hang.setAlignment(minh ? Pos.CENTER_RIGHT : Pos.CENTER_LEFT);
        hang.setId("tinNhom" + ma);
        int viTri = daVe.headMap(ma).size();
        daVe.put(ma, hang);
        cacTin.getChildren().add(viTri + 2, hang);
        trong.setVisible(false);
    }

    private boolean oCuoi() {
        return cuon.getVvalue() >= 0.96 || cacTin.getHeight() <= cuon.getViewportBounds().getHeight();
    }

    private void xuongCuoi() {
        Platform.runLater(() -> {
            layout();
            cuon.setVvalue(1);
            veCuoi.setVisible(false);
        });
    }

    private void capNhatNut() {
        gui.setDisable(dangGui || (noiDung.getText().isBlank() && tepChon == null));
    }

    private void guiTin() {
        if (gui.isDisabled()) {
            return;
        }
        if (tepChon != null) {
            guiTep(tepChon, false).exceptionally(sai -> null);
            return;
        }
        String chu = noiDung.getText().strip();
        dangGui = true;
        loi.setText("");
        capNhatNut();
        dieuKhien.gui(id, chu)
                .whenComplete((tra, sai) -> Platform.runLater(() -> {
                    dangGui = false;
                    if (sai != null) {
                        loi.setText(DoHoaView.thongBao(sai));
                    } else {
                        them(tra.getAsJsonObject("tinNhan"));
                        if (noiDung.getText().strip().equals(chu)) {
                            noiDung.clear();
                        }
                        dieuKhien.daGui();
                        xuongCuoi();
                    }
                    capNhatNut();
                }));
    }

    private Button nutSoan(String ten, Node icon, Runnable bam) {
        Button nut = DoHoaView.nut("", "nutIconSoan");
        nut.setGraphic(icon);
        nut.setAccessibleText(ten);
        nut.setTooltip(new Tooltip(ten));
        nut.setOnAction(e -> bam.run());
        return nut;
    }

    private void chonTep(boolean anh) {
        if (dangGui) return;
        FileChooser chon = new FileChooser();
        chon.setTitle(anh ? "Chọn ảnh" : "Chọn tệp");
        if (anh) chon.getExtensionFilters().add(new FileChooser.ExtensionFilter("Ảnh", "*.png", "*.jpg", "*.jpeg"));
        var tep = chon.showOpenDialog(getScene().getWindow());
        if (tep != null) {
            tepChon = tep.toPath();
            capNhatTepChon();
        }
    }

    private void capNhatTepChon() {
        xemTep.setVisible(tepChon != null);
        tenTep.setText(tepChon == null ? "" : tepChon.getFileName().toString());
        capNhatNut();
    }

    private CompletableFuture<Void> guiTep(Path tep, boolean thoai) {
        if (dangGui || dieuKhienChat.dangTruyen()) {
            var sai = new IllegalStateException("Đang gửi hoặc tải một tệp khác.");
            loi.setText(sai.getMessage());
            return CompletableFuture.failedFuture(sai);
        }
        String chu = thoai ? "" : noiDung.getText().strip();
        dangGui = true;
        loi.setText("Đang gửi…");
        capNhatNut();
        return dieuKhienChat.guiTepNhom(tep, id, chu, thoai, x -> {}).handleAsync((tin, sai) -> {
            dangGui = false;
            capNhatNut();
            if (sai != null) {
                loi.setText(DoHoaView.thongBao(sai));
                throw new CompletionException(sai);
            }
            loi.setText("");
            if (!thoai && tep.equals(tepChon)) {
                tepChon = null;
                capNhatTepChon();
                if (noiDung.getText().strip().equals(chu)) noiDung.clear();
            }
            them(tin);
            xuongCuoi();
            return null;
        }, Platform::runLater);
    }

    private void taiTep(JsonObject tin) {
        FileChooser chon = new FileChooser();
        chon.setTitle("Lưu tệp nhóm");
        chon.setInitialFileName(TruyenTepTCP.tenLuuAnToan(DuLieu.chu(tin.getAsJsonObject("tep"), "tenTep")));
        var dich = chon.showSaveDialog(getScene().getWindow());
        if (dich == null) return;
        loi.setText("Đang tải tệp…");
        dieuKhienChat.taiTepNhom(DuLieu.chu(tin, "id"), id, dich.toPath(), x -> {})
                .whenCompleteAsync((tep, sai) -> loi.setText(sai == null ? "Đã tải tệp." : DoHoaView.thongBao(sai)),
                        Platform::runLater);
    }
}
