package server.hatang;

import java.io.IOException;
import java.nio.file.Path;

/** Lệnh kiểm tra riêng bằng hội thoại giả lập. */
final class KiemTraOpenRouter {
    private KiemTraOpenRouter() {
    }

    static void chay(Path tep) throws IOException, InterruptedException {
        var ketQua = new TroLyOpenRouter(tep).goi("""
                Chỉ trả JSON với hai khóa goiY và tomTat, mỗi khóa là một mảng có hai câu tiếng Việt.
                goiY gồm hai câu trả lời của Linh cho câu cuối. tomTat gồm các ý chính.
                Giữ nguyên dữ kiện và thời hạn trong đoạn chat.
                """, """
                Linh: Mình đã chốt demo lúc 15 giờ ở phòng B105.
                Nga: Mình đặt phòng rồi. Linh gửi tệp demo cho mình trước 11 giờ được không?
                """);
        System.out.println("Gợi ý trả lời (mẫu)");
        TroLyOpenRouter.docCacDong(ketQua, "goiY", 2).forEach(dong -> System.out.println("- " + dong.getAsString()));
        System.out.println("Tóm tắt hội thoại (mẫu)");
        TroLyOpenRouter.docCacDong(ketQua, "tomTat", 2).forEach(dong -> System.out.println("- " + dong.getAsString()));
    }
}
