USE nexus_javafx;
CREATE TABLE IF NOT EXISTS tep_dinh_kem_nhom (
 tin_nhan_id BIGINT NOT NULL PRIMARY KEY,
 ma_luu CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL UNIQUE,
 ten_tep VARCHAR(180) NOT NULL,
 kich_thuoc BIGINT NOT NULL,
 sha256 CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 loai_tep ENUM('tep','anh','thoai') NOT NULL,
 anh_thu MEDIUMBLOB NULL,
 FOREIGN KEY(tin_nhan_id) REFERENCES tin_nhan_nhom(id) ON DELETE CASCADE
) ENGINE=InnoDB;
