# Nhật ký phát triển

| Bước | Nội dung | Bằng chứng |
|---|---|---|
| 1 | Đọc yêu cầu Bài 08, áp công thức nhóm 06 và chọn BT02 | `BAI08-BTN-YeuCau.docx`: nhóm 06 chọn BT02 |
| 2 | Thiết kế khung M061, phòng multicast, heartbeat, unicast và tùy chọn AES-GCM | `PROTOCOL.md` |
| 3 | Xây ứng dụng Swing Java 17 và hướng dẫn demo | `src/main/java/vn/edu/socket/bai08/MulticastChat.java`, `README.md` |
| 4 | Chuyển phần join multicast sang IPv4 `DatagramChannel` sau lỗi `join6` trên macOS; thêm CSV packet log theo hostname/session | Mã đã biên dịch; cần chạy lại trên LAN và lưu file `logs/packets-*.csv` |
| 5 | Soạn 11 kịch bản trước khi chạy, gồm phòng, heartbeat, DM, history, AES, sai định danh và mất gói tầng mạng | `logs/test-matrix-template.md`; tất cả kết quả thực tế đang để trống |
| 6 | Tách UI/giao tiếp thành `client/MulticastChatClient`; thêm `server/MulticastChatServer` làm monitor read-only, log metadata và trạng thái thành viên | Client multicast trực tiếp, server không forward; hướng dẫn chạy trong `README.md` |
| 7 | Hoàn thiện backoff xin lịch sử bằng UUID request, multicast CLAIM và phản hồi unicast từ client đầu tiên hết giờ | `PROTOCOL.md`; mất CLAIM vẫn có thể dẫn tới nhiều phản hồi do UDP |
| 8 | Soạn phần phân tích số lượng truyền, điểm lỗi tập trung và khôi phục mất gói | `ANALYSIS.md`; chưa có kết quả đo thực tế |
| 9 | Chạy kiểm thử liên máy ≥ 3 máy, thu ảnh/Wireshark, đo TC10 3 lần và hoàn thiện bảng số liệu | Chưa thực hiện; cập nhật sau buổi demo thực tế |

## Phân công và đóng góp

Điền tên, MSSV, phần việc và tỉ lệ đóng góp của từng thành viên Nhóm 06 trước khi nộp.
