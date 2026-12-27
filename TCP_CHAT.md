# Chat TCP qua server

Bản TCP nằm trong package `vn.edu.socket.bai08.tcp`. Bản multicast vẫn hoạt động độc lập.

## Luồng tin nhắn

```
Client 1 ── TCP ──► Server ── TCP ──► Client 2
Client 2 ── TCP ──► Server ── TCP ──► Client 1
```

Server lưu tên và luồng gửi của từng client trong `ConcurrentHashMap`.
Mỗi kết nối có một luồng xử lý. Client có luồng đọc riêng và cập nhật Swing qua EDT.

## Chạy

Từ thư mục `BAI08-NHOM06`, biên dịch bằng Java 17 trở lên.

```sh
mkdir -p out
javac --release 17 -encoding UTF-8 -d out src/main/java/vn/edu/socket/bai08/tcp/*.java
```

Mở một terminal chạy server.

```sh
java -cp out vn.edu.socket.bai08.tcp.TcpChatServer 5060
```

Mở hai terminal khác, mỗi terminal chạy một client.

```sh
java -cp out vn.edu.socket.bai08.tcp.TcpChatClient 127.0.0.1 5060 client1
java -cp out vn.edu.socket.bai08.tcp.TcpChatClient 127.0.0.1 5060 client2
```

Xác nhận thông tin trong hộp thoại. Ở client1, nhập `client2` vào ô người nhận.
Ở client2, nhập `client1`. Dùng `*` để gửi cho tất cả client khác.
Nếu chạy trên hai máy, nhập địa chỉ IP của máy chạy server vào hộp thoại kết nối.

## Định dạng

Mỗi frame gồm 1 byte lệnh, 4 byte độ dài header và header UTF-8.
Lệnh LOGIN là 0x01, TEXT là 0x02. Header gồm ID, người gửi, người nhận,
TTL, burnAfterRead, tên tệp, kích thước tệp và nội dung text.
Các trường văn bản được mã hóa Base64 URL để phân tách bằng dấu `|`.
Bản này chỉ triển khai chat văn bản. TTL, tự hủy và truyền tệp chưa được triển khai.
