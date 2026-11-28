package client.view;

import client.controller.ChatLanController;
import client.controller.ChatLanController.Phien;
import client.hatang.UdpLan;
import client.hatang.UdpLan.CheDo;
import client.hatang.UdpLan.Mang;
import client.hatang.UdpLan.Tin;
import javafx.application.Platform;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.RadioButton;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextFormatter;
import javafx.scene.control.ToggleGroup;
import javafx.scene.input.KeyCode;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

/** Giao diện thử gửi tin UDP giữa các máy trong LAN. */
final class ChatLanView extends BorderPane implements AutoCloseable {
    private static final int SO_TIN_HIEN_THI = 150;
    private static final DateTimeFormatter DINH_DANG_GIO = DateTimeFormatter.ofPattern("HH:mm");

    private final ChatLanController dieuKhien = new ChatLanController(Platform::runLater);
    private final String tenGui;
    private final ComboBox<Mang> mang = new ComboBox<>();
    private final RadioButton broadcast = new RadioButton("Broadcast");
    private final RadioButton multicast = new RadioButton("Multicast");
    private final Button taiMang = DoHoaView.nut("Làm mới", "nutHoSoPhu");
    private final Button batTat = DoHoaView.nut("Bắt đầu", "nutHoSoChinh");
    private final Label trangThai = DoHoaView.nhan("", "giaTriHoSo");
    private final Label loi = DoHoaView.nhan("", "loiChat");
    private final Label trong = DoHoaView.nhan("Chưa có tin nhắn LAN.", "moTaHoiThoai");
    private final VBox cacTin = new VBox(10);
    private final ScrollPane cuon = new ScrollPane(cacTin);
    private final TextArea noiDung = new TextArea();
    private final Label dem = DoHoaView.nhan("", "chuGoiY");
    private final Button gui = DoHoaView.nut("Gửi", "nutGui");
    private List<Mang> cacMang = List.of();
    private Phien phien;
    private boolean dangQuet, dangNghe, dangGui, daDong;

    ChatLanView(String tenHienThi) {
        tenGui = tenHienThi;
        setId("chatLan");
        getStyleClass().add("vungChat");
        setTop(dau());
        cacTin.getStyleClass().add("cacTinNhan");
        cacTin.getChildren().add(trong);
        trong.managedProperty().bind(trong.visibleProperty());
        cuon.getStyleClass().add("lichSuChat");
        cuon.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        cuon.setFitToWidth(true);
        setCenter(cuon);
        setBottom(oSoan());
        sceneProperty().addListener((observable, cu, moi) -> {
            if (cu != null && moi == null) {
                close();
            }
        });
        quetMang();
    }

    private VBox dau() {
        ToggleGroup cheDo = new ToggleGroup();
        broadcast.setId("broadcastChatLan");
        multicast.setId("multicastChatLan");
        broadcast.setToggleGroup(cheDo);
        multicast.setToggleGroup(cheDo);
        broadcast.setSelected(true);
        cheDo.selectedToggleProperty().addListener((observable, cu, moi) -> {
            loi.setText("");
            capNhatMang();
        });
        HBox chonCheDo = new HBox(16, broadcast, multicast);
        chonCheDo.setAlignment(Pos.CENTER_LEFT);
        mang.setId("mangChatLan");
        mang.setPromptText("Chọn giao diện mạng");
        mang.setAccessibleText("Giao diện mạng IPv4");
        mang.setPrefWidth(245);
        mang.valueProperty().addListener((observable, cu, moi) -> capNhatTrangThai());
        taiMang.setId("taiMangChatLan");
        taiMang.setOnAction(e -> quetMang());
        batTat.setId("batTatChatLan");
        batTat.setOnAction(e -> {
            if (!dangNghe) {
                moKenh();
            } else {
                dongKenh();
                capNhatTrangThai();
                loi.setText("");
            }
        });
        FlowPane tuyChon = new FlowPane(12, 8, mang, taiMang, batTat);
        tuyChon.setAlignment(Pos.CENTER_LEFT);
        trangThai.setId("trangThaiChatLan");
        trangThai.setWrapText(true);
        loi.setWrapText(true);
        loi.visibleProperty().bind(loi.textProperty().isNotEmpty());
        loi.managedProperty().bind(loi.visibleProperty());
        Label ghiChu = DoHoaView.nhan("Tin truyền bằng UDP trong LAN. Lịch sử chỉ giữ trong phiên này.",
                "moTaHoiThoai");
        ghiChu.setWrapText(true);
        VBox dau = new VBox(9, DoHoaView.nhan("Chat mạng LAN", "tenHoiThoai"),
                chonCheDo, tuyChon, trangThai, ghiChu, loi);
        dau.getStyleClass().addAll("dauHoiThoai", "trangHoSo");
        return dau;
    }

    private VBox oSoan() {
        noiDung.setId("noiDungChatLan");
        noiDung.setPromptText("Viết tin nhắn LAN…");
        noiDung.setWrapText(true);
        noiDung.setPrefRowCount(2);
        noiDung.getStyleClass().add("oSoanTin");
        noiDung.setTextFormatter(new TextFormatter<String>(
                doi -> doi.getControlNewText().length() <= 2 * UdpLan.MAX_NOI_DUNG_UTF8 ? doi : null));
        noiDung.textProperty().addListener((o, cu, moi) -> capNhatNutGui());
        noiDung.addEventFilter(javafx.scene.input.KeyEvent.KEY_PRESSED, e -> {
            if (e.getCode() == KeyCode.ENTER && !e.isShiftDown()) {
                e.consume();
                guiTin();
            }
        });
        gui.setId("guiTinChatLan");
        gui.setAccessibleText("Gửi tin qua UDP");
        gui.setOnAction(e -> guiTin());
        HBox.setHgrow(noiDung, Priority.ALWAYS);
        HBox hang = new HBox(10, noiDung, gui);
        hang.setAlignment(Pos.CENTER_LEFT);
        VBox khung = new VBox(hang);
        khung.getStyleClass().add("khungSoan");
        VBox soan = new VBox(6, khung, dem);
        soan.getStyleClass().add("vungSoan");
        return soan;
    }

    private void quetMang() {
        if (daDong || dangQuet || phien != null) {
            return;
        }
        dangQuet = true;
        loi.setText("");
        capNhatTrangThai();
        dieuKhien.quetMang().whenCompleteAsync((ketQua, sai) -> {
            if (daDong) {
                return;
            }
            dangQuet = false;
            cacMang = sai == null ? ketQua : List.of();
            capNhatMang();
            if (sai != null) {
                loi.setText("Chưa đọc được danh sách mạng. " + DoHoaView.thongBao(sai));
            }
        }, Platform::runLater);
    }

    private void capNhatMang() {
        Mang daChon = mang.getValue();
        List<Mang> hopLe = cheDo() == CheDo.BROADCAST
                ? cacMang.stream().filter(m -> m.broadcast() != null).toList()
                : cacMang;
        mang.getItems().setAll(hopLe);
        if (daChon != null && hopLe.contains(daChon)) {
            mang.setValue(daChon);
        } else {
            mang.getSelectionModel().selectFirst();
        }
        capNhatTrangThai();
    }

    private CheDo cheDo() {
        return broadcast.isSelected() ? CheDo.BROADCAST : CheDo.MULTICAST;
    }

    private void moKenh() {
        Mang daChon = mang.getValue();
        if (daDong || daChon == null || phien != null || dangQuet) {
            return;
        }
        Phien luot = dieuKhien.mo(cheDo(), daChon, this::veTin, this::loiNhan);
        phien = luot;
        loi.setText("");
        capNhatTrangThai();
        luot.sanSang().whenCompleteAsync((moi, sai) -> {
            if (phien != luot) {
                return;
            }
            if (sai == null) {
                dangNghe = true;
            } else {
                dongKenh();
                loi.setText("Chưa mở được kênh LAN. " + DoHoaView.thongBao(sai));
            }
            capNhatTrangThai();
            if (sai == null) {
                noiDung.requestFocus();
            }
        }, Platform::runLater);
    }

    private void loiNhan(Phien luot, IOException sai) {
        if (phien == luot) {
            dongKenh();
            loi.setText("Kênh LAN đã dừng. " + DoHoaView.thongBao(sai));
            capNhatTrangThai();
        }
    }

    private void capNhatTrangThai() {
        boolean choMo = phien != null && !dangNghe;
        mang.setDisable(daDong || phien != null || dangQuet || mang.getItems().isEmpty());
        broadcast.setDisable(daDong || phien != null);
        multicast.setDisable(daDong || phien != null);
        taiMang.setDisable(daDong || dangQuet || phien != null);
        batTat.setDisable(daDong || dangQuet || choMo || mang.getValue() == null);
        boolean laBroadcast = cheDo() == CheDo.BROADCAST;
        batTat.setText(choMo ? "Đang mở…" : !dangNghe ? laBroadcast ? "Bắt đầu" : "Tham gia"
                : laBroadcast ? "Dừng" : "Rời nhóm");
        if (dangNghe) {
            String dich = laBroadcast
                    ? mang.getValue().broadcast().getHostAddress() + ":" + UdpLan.CONG_BROADCAST
                    : UdpLan.DIA_CHI_NHOM + ":" + UdpLan.CONG_MULTICAST;
            trangThai.setText("Đang nghe " + (laBroadcast ? "Broadcast" : "Multicast") + " · " + dich);
        } else if (choMo || dangQuet) {
            trangThai.setText(choMo ? "Đang mở kênh UDP…" : "Đang tìm giao diện mạng…");
        } else {
            trangThai.setText(mang.getValue() == null
                    ? "Chưa có giao diện mạng phù hợp." : "Chưa bắt đầu. Chọn mạng và chế độ để thử.");
        }
        noiDung.setDisable(!dangNghe);
        capNhatNutGui();
    }

    private void capNhatNutGui() {
        String chu = noiDung.getText().strip();
        int dai = tinhByte(chu);
        gui.setDisable(!dangNghe || dangGui || chu.isEmpty() || dai > UdpLan.MAX_NOI_DUNG_UTF8);
        dem.setText(dai + " / " + UdpLan.MAX_NOI_DUNG_UTF8 + " byte UTF-8");
        dem.getStyleClass().remove("loiChat");
        if (dai > UdpLan.MAX_NOI_DUNG_UTF8) {
            dem.getStyleClass().add("loiChat");
        }
    }

    private void guiTin() {
        if (gui.isDisabled()) {
            return;
        }
        Phien luot = phien;
        String chu = noiDung.getText().strip();
        dangGui = true;
        loi.setText("");
        capNhatNutGui();
        luot.gui(tenGui, chu).whenCompleteAsync((x, sai) -> {
            if (luot != phien) {
                return;
            }
            dangGui = false;
            if (sai != null) {
                loi.setText("Chưa gửi được tin LAN. " + DoHoaView.thongBao(sai));
            } else if (noiDung.getText().strip().equals(chu)) {
                noiDung.clear();
            }
            capNhatNutGui();
        }, Platform::runLater);
    }

    private void veTin(Phien luot, List<Tin> moi) {
        if (phien != luot || moi.isEmpty()) {
            return;
        }
        boolean oCuoi = cuon.getVvalue() >= 0.96 || cacTin.getHeight() <= cuon.getViewportBounds().getHeight();
        trong.setVisible(false);
        String gio = LocalTime.now().format(DINH_DANG_GIO);
        for (Tin tin : moi) {
            Label tacGia = DoHoaView.nhan(tin.ten() + " · " + gio, "mocGio");
            Label chu = DoHoaView.nhan(tin.noiDung(), "bongTinBan");
            tacGia.setWrapText(true);
            chu.setWrapText(true);
            chu.setMaxWidth(470);
            VBox bong = new VBox(4, tacGia, chu);
            bong.setFillWidth(false);
            cacTin.getChildren().add(bong);
        }
        int thua = cacTin.getChildren().size() - SO_TIN_HIEN_THI - 1;
        if (thua > 0) {
            cacTin.getChildren().remove(1, thua + 1);
        }
        if (oCuoi) {
            layout();
            cuon.setVvalue(1);
        }
    }

    private void dongKenh() {
        if (phien != null) {
            phien.close();
            phien = null;
        }
        dangNghe = false;
        dangGui = false;
        noiDung.clear();
        cacTin.getChildren().setAll(trong);
        trong.setVisible(true);
    }

    @Override
    public void close() {
        daDong = true;
        dongKenh();
        capNhatTrangThai();
    }

    private static int tinhByte(String chu) {
        return chu.getBytes(StandardCharsets.UTF_8).length;
    }

}
