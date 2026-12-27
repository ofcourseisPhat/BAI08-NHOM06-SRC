# Bài 08 Chat multicast nhiều phòng — Nhóm 06

Project Java SE 17 cho đề BT02. Nhóm 06 được phân BT02 theo `(06 mod 5) + 1`. Source được tách thành `client/MulticastChatClient.java` và `server/MulticastChatServer.java`. Client có giao diện Swing, chat multicast theo phòng, danh sách thành viên qua heartbeat, nhắn riêng unicast, xin 20 tin gần nhất, và tùy chọn mã hóa AES-GCM theo mật khẩu phòng. Server là tiến trình giám sát read-only; nó không chuyển tiếp nội dung chat. Client gửi multicast trực tiếp tới các client cùng phòng.

## Cấu hình nhóm

- Định danh gói: `M061` (4 byte ASCII), phiên bản 1.
- Phòng 1: `239.255.6.1:5060`; phòng 2: `239.255.6.2:5060`.
- TTL multicast mặc định: 1.
- Tỉ lệ mất gói riêng: `5% × ((06 mod 3) + 1) = 5%`. Ứng dụng không tự drop gói mặc định; dùng công cụ ở tầng mạng để lấy số đo kiểm thử.
- Cổng UDP unicast được công bố trong JOIN là cổng tạm của phiên để hỗ trợ nhiều phiên trên cùng máy; cổng multicast cố định theo đề là 5060.

## Chạy

Cần JDK 17+. Mở thư mục này trong NetBeans hoặc chạy từ terminal:

```sh
mvn clean package
# Terminal 1: mở monitor server, chọn card mạng IPv4 đầu tiên phù hợp
mvn exec:java -Dexec.mainClass=vn.edu.socket.bai08.server.MulticastChatServer
# Liệt kê card multicast IPv4 trước khi chọn (tuỳ chọn)
mvn exec:java -Dexec.mainClass=vn.edu.socket.bai08.server.MulticastChatServer -Dexec.args=--list
# Terminal 2 hoặc các máy client: chạy giao diện chat
mvn exec:java -Dexec.mainClass=vn.edu.socket.bai08.client.MulticastChatClient
```

Để chọn card cụ thể cho server, truyền tên interface làm đối số, ví dụ `-Dexec.args=en0`. Server có thể chạy trên một trong các máy hoặc một máy giám sát cùng LAN. Nó tham gia hai nhóm để đọc metadata, trạng thái thành viên và ghi `logs/server-<hostname>-<timestamp>.csv`; payload tin nhắn không được ghi. Nếu không muốn chạy monitor, các client vẫn chat được trực tiếp.

Khi mở app, nhập tên, chọn phòng và card mạng IPv4 đang kết nối LAN. Để vào phòng có mã hóa, mọi thành viên nhập cùng một mật khẩu; để thử dữ liệu rõ, để trống. Cho phép Java nhận/gửi UDP trên firewall. Multicast thường chỉ hoạt động trong cùng LAN và có thể bị Wi-Fi/router chặn tính năng multicast hoặc client isolation. Mã dùng IPv4 `DatagramChannel` để tham gia nhóm trên macOS; giao diện nhận/gửi vẫn trao đổi UDP datagram.

## Demo bắt buộc

1. Mở ít nhất 4 phiên trên tối thiểu 3 máy, chia vào 2 phòng; xác nhận không nhìn thấy tin phòng khác.
2. Kill cưỡng bức một phiên; xác nhận phiên đó rời danh sách sau tối đa 15 giây kể từ heartbeat cuối.
3. Mở hai phiên trên một máy; thử chat tiếng Việt có dấu và nhiều người gửi gần đồng thời.
4. Thử nhắn riêng, một người vào sau xin lịch sử 20 tin, rồi thử phòng có mật khẩu và kiểm tra payload bằng Wireshark.
5. Chạy server monitor song song khi cần minh chứng trạng thái; client vẫn trao đổi chat trực tiếp. Ghi điều kiện mạng, ảnh/log và kết quả thật vào `logs/` và bảng kiểm thử trước khi nộp. Mỗi phiên tự tạo `logs/packets-<hostname>-<session>.csv` gồm sequence, thời điểm gửi/nhận và chiều gói. Chạy TC10 ít nhất 3 lần, tính tỉ lệ mất thực đo và trung bình. Không ghi kết quả đo chưa chạy.

Phần giải thích số lượng gói, điểm lỗi tập trung, phát hiện mất và hướng khôi phục nằm trong `ANALYSIS.md`; nhóm cần bổ sung số liệu đo thực tế và bằng chứng demo.

## Hạn chế cần nêu trong báo cáo

UDP multicast không bảo đảm giao nhận. Mất gói ứng dụng chỉ bật tùy chọn JVM `-Dbai08.simulateLoss=true` cho thử nội bộ; không dùng số đó làm kết quả mất gói tầng mạng. Heartbeat bị mất có thể làm thành viên bị xóa nhầm trong thời gian ngắn. Lịch sử nằm trong RAM của từng phiên và được phản hồi bởi thành viên đầu tiên xử lý yêu cầu; nó không phải kho lưu trữ bền vững. PBKDF2 dùng salt cố định theo phòng để các máy cùng mật khẩu tạo được cùng khóa; AES-GCM vẫn dùng nonce ngẫu nhiên cho từng tin.
