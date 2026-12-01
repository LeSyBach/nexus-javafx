package server.dao;

import server.model.LoiNghiepVuModel;
import server.model.KetQuaLuuModel;
import server.model.TepModel.ThongTin;

import com.google.gson.*;
import giaothuc.DuLieu;

import java.sql.*;
import java.util.*;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * Lưu thành viên và tin nhắn nhóm. Mọi truy vấn đọc/ghi tin đều kiểm tra thành viên.
 */
public final class NhomChatDao {
    private static final String chonNhom = """
            SELECT g.id,g.ten,g.nguoi_tao_id,g.anh_dai_dien IS NOT NULL co_anh,COALESCE(t.tao_luc,g.tao_luc) hoat_dong,
                LEFT(t.noi_dung,80) tin_cuoi,
                (SELECT COUNT(*) FROM thanh_vien_nhom v WHERE v.nhom_id=g.id) so_thanh_vien
            FROM nhom_chat g
            LEFT JOIN tin_nhan_nhom t ON t.id=(SELECT MAX(m.id) FROM tin_nhan_nhom m WHERE m.nhom_id=g.id)
            """;
    private static final String chonTin = """
            SELECT t.id,t.nhom_id,t.nguoi_gui_id,t.ma_gui,t.noi_dung,t.tao_luc,u.ten_hien_thi,
                   p.ten_tep,p.kich_thuoc,p.loai_tep,p.sha256
            FROM tin_nhan_nhom t JOIN nguoi_dung u ON u.id=t.nguoi_gui_id
            LEFT JOIN tep_dinh_kem_nhom p ON p.tin_nhan_id=t.id
            """;
    private static final Gson JSON = new Gson();
    private final CSDLDao csdl;

    public NhomChatDao(CSDLDao csdl) {
        this.csdl = csdl;
    }

    public long tao(long nguoi, String ten, String ma, Set<Long> ban, byte[] anh) throws SQLException {
        ten = ten.strip();
        if (ten.isEmpty() || ten.length() > 80 || ten.chars().anyMatch(Character::isISOControl) ||
                ban.isEmpty() || ban.size() > 29 || ban.contains(nguoi)) {
            throw new LoiNghiepVuModel("nhomSai",
                    "Nhập tên nhóm tối đa 80 ký tự và chọn từ 1 đến 29 bạn bè.");
        }
        try (Connection db = csdl.moKetNoi()) {
            db.setAutoCommit(false);
            try {
                try (PreparedStatement tim = db.prepareStatement(
                        "SELECT id FROM nhom_chat WHERE nguoi_tao_id=? AND ma_tao=?")) {
                    tim.setLong(1, nguoi);
                    tim.setString(2, ma);
                    try (ResultSet dong = tim.executeQuery()) {
                        if (dong.next()) {
                            long id = dong.getLong(1);
                            db.commit();
                            return id;
                        }
                    }
                }
                try (PreparedStatement tim = db.prepareStatement(
                        "SELECT 1 FROM ban_be WHERE nguoi_nho_id=? AND nguoi_lon_id=? AND trang_thai='ban_be'")) {
                    for (long id : ban) {
                        tim.setLong(1, Math.min(nguoi, id));
                        tim.setLong(2, Math.max(nguoi, id));
                        try (ResultSet dong = tim.executeQuery()) {
                            if (!dong.next()) {
                                throw new LoiNghiepVuModel("khongPhaiBanBe",
                                        "Chỉ có thể thêm bạn bè vào nhóm.");
                            }
                        }
                        TinNhanDao.kiemTraGuiRieng(db, nguoi, id);
                    }
                }
                long id;
                try (PreparedStatement lenh = db.prepareStatement(
                        "INSERT INTO nhom_chat(nguoi_tao_id,ma_tao,ten,anh_dai_dien) VALUES(?,?,?,?)",
                        Statement.RETURN_GENERATED_KEYS)) {
                    lenh.setLong(1, nguoi);
                    lenh.setString(2, ma);
                    lenh.setString(3, ten);
                    lenh.setBytes(4, anh);
                    lenh.executeUpdate();
                    try (ResultSet khoa = lenh.getGeneratedKeys()) {
                        if (!khoa.next()) {
                            throw new SQLException("Thiếu mã nhóm");
                        }
                        id = khoa.getLong(1);
                    }
                }
                try (PreparedStatement them = db.prepareStatement(
                        "INSERT INTO thanh_vien_nhom VALUES(?,?)")) {
                    them.setLong(1, id);
                    them.setLong(2, nguoi);
                    them.addBatch();
                    for (long banId : ban) {
                        them.setLong(2, banId);
                        them.addBatch();
                    }
                    them.executeBatch();
                }
                db.commit();
                return id;
            } catch (SQLException | RuntimeException sai) {
                db.rollback();
                throw sai;
            }
        }
    }

    public Set<Long> thanhVien(long id) throws SQLException {
        try (Connection db = csdl.moKetNoi(); PreparedStatement tim = db.prepareStatement(
                "SELECT nguoi_dung_id FROM thanh_vien_nhom WHERE nhom_id=?")) {
            tim.setLong(1, id);
            Set<Long> ds = new HashSet<>();
            try (ResultSet dong = tim.executeQuery()) {
                while (dong.next()) {
                    ds.add(dong.getLong(1));
                }
            }
            return ds;
        }
    }

    private void kiemTraThanhVien(Connection db, long nguoi, long nhom) throws SQLException {
        try (PreparedStatement tim = db.prepareStatement(
                "SELECT 1 FROM thanh_vien_nhom WHERE nhom_id=? AND nguoi_dung_id=?")) {
            tim.setLong(1, nhom);
            tim.setLong(2, nguoi);
            try (ResultSet dong = tim.executeQuery()) {
                if (!dong.next()) {
                    throw new LoiNghiepVuModel("khongThuocNhom", "Bạn không thuộc nhóm này.");
                }
            }
        }
    }

    public void kiemTraThanhVien(long nguoi, long nhom) throws SQLException {
        try (Connection db = csdl.moKetNoi()) {
            kiemTraThanhVien(db, nguoi, nhom);
        }
    }

    public JsonArray danhSachThanhVien(long nguoi, long nhom) throws SQLException {
        try (Connection db = csdl.moKetNoi(); PreparedStatement tim = db.prepareStatement("""
                SELECT u.id,u.ten_hien_thi,g.nguoi_tao_id=u.id AS chu_nhom
                FROM thanh_vien_nhom v JOIN nguoi_dung u ON v.nguoi_dung_id=u.id
                JOIN nhom_chat g ON g.id=v.nhom_id
                WHERE v.nhom_id=? ORDER BY chu_nhom DESC,u.ten_hien_thi,u.id
                """)) {
            kiemTraThanhVien(db, nguoi, nhom);
            tim.setLong(1, nhom);
            JsonArray ds = new JsonArray();
            try (ResultSet dong = tim.executeQuery()) {
                while (dong.next()) {
                    ds.add(DuLieu.tao("id", dong.getString("id"), "tenHienThi", dong.getString("ten_hien_thi"),
                            "chuNhom", dong.getBoolean("chu_nhom")));
                }
            }
            return ds;
        }
    }

    private long khoaNhom(Connection db, long nhom) throws SQLException {
        try (PreparedStatement tim = db.prepareStatement("SELECT nguoi_tao_id FROM nhom_chat WHERE id=? FOR UPDATE")) {
            tim.setLong(1, nhom);
            try (ResultSet dong = tim.executeQuery()) {
                if (!dong.next()) {
                    throw new LoiNghiepVuModel("khongThuocNhom", "Không tìm thấy nhóm.");
                }
                return dong.getLong(1);
            }
        }
    }

    public void thayDoiThanhVien(long nguoi, long nhom, String thaoTac, long dich) throws SQLException {
        try (Connection db = csdl.moKetNoi()) {
            db.setAutoCommit(false);
            try {
                long chu = khoaNhom(db, nhom);
                kiemTraThanhVien(db, nguoi, nhom);
                if (thaoTac.equals("roi")) {
                    if (nguoi == chu) {
                        try (PreparedStatement chuyen = db.prepareStatement("""
                                UPDATE nhom_chat SET nguoi_tao_id=COALESCE(
                                    (SELECT MIN(nguoi_dung_id) FROM thanh_vien_nhom WHERE nhom_id=? AND nguoi_dung_id<>?),
                                    nguoi_tao_id)
                                WHERE id=?
                                """)) {
                            chuyen.setLong(1, nhom);
                            chuyen.setLong(2, nguoi);
                            chuyen.setLong(3, nhom);
                            chuyen.executeUpdate();
                        }
                    }
                    boThanhVien(db, nhom, nguoi);
                } else if (chu != nguoi || dich == nguoi) {
                    throw new LoiNghiepVuModel("khongCoQuyen", "Chỉ chủ nhóm được quản lý thành viên khác.");
                } else if (thaoTac.equals("xoa")) {
                    boThanhVien(db, nhom, dich);
                } else if (thaoTac.equals("them")) {
                    themThanhVien(db, nhom, nguoi, dich);
                } else {
                    throw new IllegalArgumentException();
                }
                db.commit();
            } catch (SQLException | RuntimeException loi) {
                db.rollback();
                throw loi;
            }
        }
    }

    private void themThanhVien(Connection db, long nhom, long chu, long dich) throws SQLException {
        try (PreparedStatement tim = db.prepareStatement(
                "SELECT 1 FROM ban_be WHERE nguoi_nho_id=? AND nguoi_lon_id=? AND trang_thai='ban_be'")) {
            tim.setLong(1, Math.min(chu, dich));
            tim.setLong(2, Math.max(chu, dich));
            try (ResultSet dong = tim.executeQuery()) {
                if (!dong.next()) {
                    throw new LoiNghiepVuModel("khongPhaiBanBe", "Chỉ có thể thêm bạn bè vào nhóm.");
                }
            }
        }
        TinNhanDao.kiemTraGuiRieng(db, chu, dich);
        try (PreparedStatement them = db.prepareStatement("""
                INSERT IGNORE INTO thanh_vien_nhom(nhom_id,nguoi_dung_id)
                SELECT ?,? FROM DUAL WHERE (SELECT COUNT(*) FROM thanh_vien_nhom WHERE nhom_id=?) < 30
                """)) {
            them.setLong(1, nhom);
            them.setLong(2, dich);
            them.setLong(3, nhom);
            if (them.executeUpdate() == 0) {
                kiemTraThanhVien(db, dich, nhom);
            }
        } catch (LoiNghiepVuModel loi) {
            throw new LoiNghiepVuModel("nhomDay", "Nhóm đã đủ 30 thành viên.");
        }
    }

    private void boThanhVien(Connection db, long nhom, long dich) throws SQLException {
        try (PreparedStatement xoa = db.prepareStatement(
                "DELETE FROM thanh_vien_nhom WHERE nhom_id=? AND nguoi_dung_id=?")) {
            xoa.setLong(1, nhom);
            xoa.setLong(2, dich);
            xoa.executeUpdate();
        }
    }

    public JsonArray danhSach(long nguoi, Long sau) throws SQLException {
        String sql = chonNhom +
                " JOIN thanh_vien_nhom v ON v.nhom_id=g.id WHERE v.nguoi_dung_id=? AND g.id>? ORDER BY g.id LIMIT 50";
        try (Connection db = csdl.moKetNoi(); PreparedStatement tim = db.prepareStatement(sql)) {
            tim.setLong(1, nguoi);
            tim.setLong(2, sau == null ? 0 : sau);
            JsonArray ds = new JsonArray();
            try (ResultSet dong = tim.executeQuery()) {
                while (dong.next()) {
                    ds.add(docNhom(dong));
                }
            }
            return ds;
        }
    }

    public JsonObject tomTat(long id) throws SQLException {
        try (Connection db = csdl.moKetNoi();
             PreparedStatement tim = db.prepareStatement(chonNhom + " WHERE g.id=?")) {
            tim.setLong(1, id);
            try (ResultSet dong = tim.executeQuery()) {
                if (!dong.next()) {
                    throw new SQLException("Không tìm thấy nhóm");
                }
                return docNhom(dong);
            }
        }
    }

    private JsonObject docNhom(ResultSet dong) throws SQLException {
        return DuLieu.tao("id", dong.getString("id"), "tenHienThi", dong.getString("ten"),
                "chuNhomId", dong.getString("nguoi_tao_id"),
                "soThanhVien", dong.getInt("so_thanh_vien"), "coAnh", dong.getBoolean("co_anh"),
                "tinCuoi", dong.getString("tin_cuoi"),
                "hoatDong",
                dong.getTimestamp("hoat_dong").toLocalDateTime().toInstant(java.time.ZoneOffset.UTC)
                        .toString());
    }

    public String anh(long nguoi, long id) throws SQLException {
        try (Connection db = csdl.moKetNoi();
             PreparedStatement tim = db.prepareStatement("SELECT anh_dai_dien FROM nhom_chat WHERE id=?")) {
            kiemTraThanhVien(db, nguoi, id);
            tim.setLong(1, id);
            try (ResultSet dong = tim.executeQuery()) {
                if (!dong.next()) {
                    return "";
                }
                byte[] anh = dong.getBytes(1);
                return anh == null ? "" : Base64.getEncoder().encodeToString(anh);
            }
        }
    }

    public JsonObject lichSu(long nguoi, long id, Long truoc) throws SQLException {
        String sql = chonTin + " WHERE t.nhom_id=?" + (truoc == null ? "" : " AND t.id<?") +
                " ORDER BY t.id DESC LIMIT 21";
        try (Connection db = csdl.moKetNoi(); PreparedStatement tim = db.prepareStatement(sql)) {
            kiemTraThanhVien(db, nguoi, id);
            tim.setLong(1, id);
            if (truoc != null) {
                tim.setLong(2, truoc);
            }
            List<JsonObject> ds = new ArrayList<>();
            int kichThuoc = 0;
            boolean con = false;
            try (ResultSet dong = tim.executeQuery()) {
                while (dong.next()) {
                    JsonObject tin = docTin(dong);
                    kichThuoc +=
                            JSON.toJson(tin).getBytes(java.nio.charset.StandardCharsets.UTF_8).length + 1;
                    if (ds.size() == 20 || kichThuoc > 48000) {
                        con = true;
                        break;
                    }
                    ds.add(tin);
                }
            }
            Collections.reverse(ds);
            JsonArray tin = new JsonArray();
            ds.forEach(tin::add);
            return DuLieu.tao("tinNhan", tin, "coTinCu", con);
        }
    }

    public KetQuaLuuModel gui(long nguoi, long id, String noiDung, String ma) throws SQLException {
        if (noiDung.isBlank() || noiDung.length() > 4000) {
            throw new LoiNghiepVuModel("tinSai", "Tin nhắn cần 1–4.000 ký tự.");
        }
        try (Connection db = csdl.moKetNoi()) {
            kiemTraThanhVien(db, nguoi, id);
            String khoa = " WHERE t.nhom_id=? AND t.nguoi_gui_id=? AND t.ma_gui=?";
            try (PreparedStatement tim = db.prepareStatement(chonTin + khoa)) {
                tim.setLong(1, id);
                tim.setLong(2, nguoi);
                tim.setString(3, ma);
                try (ResultSet dong = tim.executeQuery()) {
                    if (dong.next()) {
                        JsonObject tin = docTin(dong);
                        if (tin.has("tep") || !noiDung.equals(DuLieu.chu(tin, "noiDung"))) {
                            throw new LoiNghiepVuModel("maGuiDaDung", "Mã gửi đã dùng cho tin khác.");
                        }
                        return new KetQuaLuuModel(tin, false);
                    }
                }
                try (PreparedStatement them = db.prepareStatement(
                        "INSERT INTO tin_nhan_nhom(nhom_id,nguoi_gui_id,ma_gui,noi_dung) VALUES(?,?,?,?)")) {
                    them.setLong(1, id);
                    them.setLong(2, nguoi);
                    them.setString(3, ma);
                    them.setString(4, noiDung);
                    them.executeUpdate();
                }
                try (ResultSet dong = tim.executeQuery()) {
                    if (!dong.next()) {
                        throw new SQLException("Không đọc được tin vừa lưu");
                    }
                    return new KetQuaLuuModel(docTin(dong), true);
                }
            }
        }
    }

    public JsonObject timTepDaGui(ThongTin thongTin) throws SQLException {
        try (Connection db = csdl.moKetNoi()) {
            kiemTraThanhVien(db, thongTin.nguoiGui(), thongTin.nhom());
            return timTepDaGui(db, thongTin);
        }
    }

    private JsonObject timTepDaGui(Connection db, ThongTin thongTin) throws SQLException {
        try (PreparedStatement tim = db.prepareStatement(
                chonTin + " WHERE t.nhom_id=? AND t.nguoi_gui_id=? AND t.ma_gui=?")) {
            tim.setLong(1, thongTin.nhom());
            tim.setLong(2, thongTin.nguoiGui());
            tim.setString(3, thongTin.maGui());
            try (ResultSet dong = tim.executeQuery()) {
                if (!dong.next()) {
                    return null;
                }
                JsonObject tin = docTin(dong);
                if (!tin.has("tep") || !thongTin.sha().equals(dong.getString("sha256")) ||
                        !thongTin.ten().equals(dong.getString("ten_tep")) ||
                        thongTin.kichThuoc() != dong.getLong("kich_thuoc") ||
                        thongTin.tinThoai() != "thoai".equals(dong.getString("loai_tep")) ||
                        !thongTin.noiDung().equals(dong.getString("noi_dung"))) {
                    throw new LoiNghiepVuModel("maGuiDaDung", "Mã gửi đã dùng cho tin khác.");
                }
                return tin;
            }
        }
    }

    public KetQuaLuuModel hoanTatTep(ThongTin thongTin, Path tam, Path dich, String ma, byte[] anh)
            throws SQLException, IOException {
        boolean daLuuTep = false;
        boolean daCommit = false;
        try (Connection db = csdl.moKetNoi()) {
            db.setAutoCommit(false);
            try {
                khoaNhom(db, thongTin.nhom());
                kiemTraThanhVien(db, thongTin.nguoiGui(), thongTin.nhom());
                JsonObject daGui = timTepDaGui(db, thongTin);
                if (daGui != null) {
                    db.commit();
                    return new KetQuaLuuModel(daGui, false);
                }
                long tinId;
                try (PreparedStatement them = db.prepareStatement(
                        "INSERT INTO tin_nhan_nhom(nhom_id,nguoi_gui_id,ma_gui,noi_dung) VALUES(?,?,?,?)",
                        Statement.RETURN_GENERATED_KEYS)) {
                    them.setLong(1, thongTin.nhom());
                    them.setLong(2, thongTin.nguoiGui());
                    them.setString(3, thongTin.maGui());
                    them.setString(4, thongTin.noiDung());
                    them.executeUpdate();
                    try (ResultSet khoa = them.getGeneratedKeys()) {
                        if (!khoa.next()) throw new SQLException("Thiếu mã tin nhóm.");
                        tinId = khoa.getLong(1);
                    }
                }
                try (PreparedStatement them = db.prepareStatement("""
                        INSERT INTO tep_dinh_kem_nhom(tin_nhan_id,ma_luu,ten_tep,kich_thuoc,sha256,loai_tep,anh_thu)
                        VALUES(?,?,?,?,?,?,?)
                        """)) {
                    them.setLong(1, tinId);
                    them.setString(2, ma);
                    them.setString(3, thongTin.ten());
                    them.setLong(4, thongTin.kichThuoc());
                    them.setString(5, thongTin.sha());
                    them.setString(6, thongTin.tinThoai() ? "thoai" : anh == null ? "tep" : "anh");
                    them.setBytes(7, anh);
                    them.executeUpdate();
                }
                Files.move(tam, dich, StandardCopyOption.ATOMIC_MOVE);
                daLuuTep = true;
                JsonObject tin = timTepDaGui(db, thongTin);
                db.commit();
                daCommit = true;
                return new KetQuaLuuModel(tin, true);
            } catch (SQLException | IOException | RuntimeException loi) {
                db.rollback();
                throw loi;
            }
        } finally {
            if (daLuuTep && !daCommit) Files.deleteIfExists(dich);
        }
    }

    public TepDao.TepDaLuu docTep(long nguoi, long nhom, long tin, boolean layAnh) throws SQLException {
        String sql = """
                SELECT p.ma_luu,p.ten_tep,p.kich_thuoc,p.sha256,p.loai_tep%s
                FROM tep_dinh_kem_nhom p JOIN tin_nhan_nhom t ON t.id=p.tin_nhan_id
                JOIN thanh_vien_nhom v ON v.nhom_id=t.nhom_id
                WHERE t.id=? AND t.nhom_id=? AND v.nguoi_dung_id=?
                """.formatted(layAnh ? ",p.anh_thu" : "");
        try (Connection db = csdl.moKetNoi(); PreparedStatement tim = db.prepareStatement(sql)) {
            tim.setLong(1, tin);
            tim.setLong(2, nhom);
            tim.setLong(3, nguoi);
            try (ResultSet dong = tim.executeQuery()) {
                if (!dong.next()) {
                    throw new LoiNghiepVuModel("khongCoQuyenTai", "Bạn không có quyền tải tệp trong nhóm này.");
                }
                return new TepDao.TepDaLuu(dong.getString("ma_luu"), dong.getLong("kich_thuoc"),
                        dong.getString("sha256"), dong.getString("ten_tep"), dong.getString("loai_tep"),
                        layAnh ? dong.getBytes("anh_thu") : null);
            }
        }
    }

    private JsonObject docTin(ResultSet dong) throws SQLException {
        JsonObject tin = DuLieu.tao("id", dong.getString("id"), "nhomId", dong.getString("nhom_id"), "nguoiGuiId",
                dong.getString("nguoi_gui_id"),
                "tenNguoiGui", dong.getString("ten_hien_thi"), "maGui", dong.getString("ma_gui"),
                "noiDung", dong.getString("noi_dung"),
                "taoLuc", dong.getTimestamp("tao_luc").toLocalDateTime().toInstant(java.time.ZoneOffset.UTC)
                        .toString());
        if (dong.getString("ten_tep") != null) {
            tin.add("tep", DuLieu.tao("tenTep", dong.getString("ten_tep"), "kichThuoc", dong.getLong("kich_thuoc"),
                    "loaiTep", dong.getString("loai_tep"), "sha256", dong.getString("sha256")));
        }
        return tin;
    }
}
