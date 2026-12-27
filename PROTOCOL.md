# Giao thức ứng dụng M061

## Quy ước chung

Mỗi thông điệp là một UDP datagram. Các trường dùng ASCII và phân cách bằng byte `|` (`0x7C`); nội dung UTF-8 được mã hóa Base64 URL-safe không padding trước khi ghép. Vì UUID, số thứ tự và nội dung có độ dài thay đổi, giao thức dùng độ dài biến thiên thay vì các trường nhị phân có kích thước cố định. Bộ nhận bỏ gói sai định danh `M061`, sai định dạng hoặc sai phòng. Mã định danh chiếm đúng 4 byte đầu.

### Datagram multicast

```text
M061|room|type|sessionUUID|nameB64|replyPort|sequence|timestampMs|payloadB64
```

| Trường theo thứ tự | Kích thước trên dây | Kiểu / mã hóa | Ý nghĩa |
|---|---:|---|---|
| Định danh | 4 byte | ASCII | `M061`: nhóm 06, phiên bản 1 |
| Dấu phân cách | 1 byte | ASCII `|` | Phân cách trường |
| `room` | 1 byte | ASCII số | `1` hoặc `2`, ánh xạ tới địa chỉ phòng |
| Dấu phân cách | 1 byte | ASCII `|` | Phân cách trường |
| `type` | 2–13 byte | ASCII | `JOIN`, `MSG`, `HEARTBEAT`, `LEAVE`, `HISTORY_REQ`, `HISTORY_CLAIM` |
| Dấu phân cách | 1 byte | ASCII `|` | Phân cách trường |
| `sessionUUID` | 36 byte | UUID dạng ASCII | Định danh phiên, loại gói của chính mình |
| Dấu phân cách | 1 byte | ASCII `|` | Phân cách trường |
| `nameB64` | 0–biến thiên | Base64 URL-safe | Tên UTF-8 người dùng |
| Dấu phân cách | 1 byte | ASCII `|` | Phân cách trường |
| `replyPort` | 1–5 byte | Số ASCII | Cổng UDP tạm nhận DM và HISTORY |
| Dấu phân cách | 1 byte | ASCII `|` | Phân cách trường |
| `sequence` | 1–19 byte | Số nguyên không âm ASCII | Tăng dần theo phiên, phát hiện khoảng trống/trùng |
| Dấu phân cách | 1 byte | ASCII `|` | Phân cách trường |
| `timestampMs` | 1–19 byte | Số nguyên ASCII | Unix epoch milliseconds |
| Dấu phân cách | 1 byte | ASCII `|` | Phân cách trường |
| `payloadB64` | 0–biến thiên | Base64 URL-safe | Rỗng với gói điều khiển; với MSG chứa UTF-8 hoặc nonce + AES-GCM ciphertext |

Mỗi datagram multicast có 8 dấu phân cách. Tất cả trường có kích thước biến thiên được giới hạn bởi kích thước UDP và buffer nhận của chương trình (8.192 byte); không có trường length riêng vì ranh giới trường được xác định bằng `|`.

## Gói unicast

### Tin nhắn riêng

```text
M061|room|DM|senderUUID|receiverUUID|sequence|senderNameB64|receiverPortB64|payloadB64
```

Định danh 4 byte; các trường còn lại dùng ASCII/Base64 URL-safe như khung multicast. `senderUUID` và `receiverUUID` là 36 byte mỗi UUID. `receiverPortB64` là cổng phiên đích được mã hóa Base64.

### Phản hồi lịch sử

```text
M061|room|HISTORY|senderUUID|senderNameB64|replyPort|sequence|timestampMs|payloadB64
```

Người mới multicast `HISTORY_REQ` với UUID yêu cầu trong payload. Mỗi thành viên chờ ngẫu nhiên 150–900 ms. Thành viên hết giờ đầu tiên multicast `HISTORY_CLAIM` mang UUID yêu cầu rồi gửi tối đa 20 tin gần nhất qua unicast. Client nhận CLAIM hủy timer tương ứng. UUID trong payload HISTORY giúp người yêu cầu nhận đúng phản hồi và bỏ phản hồi trễ. Mất gói CLAIM có thể khiến hơn một thành viên trả lời; đây là giới hạn UDP và cơ chế không có ACK.

## Tham số nhóm và sơ đồ

- Nhóm multicast: phòng 1 `239.255.6.1:5060`; phòng 2 `239.255.6.2:5060`.
- TTL mặc định 1. Tỉ lệ mất gói giả lập theo công thức nhóm 06 là 5%, nhưng mô phỏng trong ứng dụng mặc định tắt. Chỉ bật cho kiểm tra nội bộ bằng JVM property `-Dbai08.simulateLoss=true`; số liệu kiểm thử chính phải dùng công cụ mất gói ở tầng mạng.
- Mỗi phiên nhận unicast trên cổng tạm do hệ điều hành cấp và quảng bá cổng trong gói JOIN. Cách này hỗ trợ nhiều phiên trên cùng một máy; multicast dùng cổng quy định 5060.

```text
                         ┌──── MulticastChatServer (read-only monitor/log) ────┐
                         │ subscribes to both groups; does not forward packets │
                         └───────────────────▲─────────────────────────────────┘
                                             │ monitor copy
Máy A / Client Swing ─┬─ multicast phòng 1 ─┴─ 239.255.6.1:5060 ── Client Swing / Máy B
                      └─ multicast phòng 2 ──── 239.255.6.2:5060 ── Client Swing / Máy C
       │                                                                   │
       └────────────── DM/HISTORY UDP unicast theo IP:cổng JOIN ───────────┘

Trong mỗi client: EDT (giao diện) | multicast receive thread | unicast receive thread
                  heartbeat scheduler (5 giây) | UDP send từ thao tác UI
Trong server: một multicast receive loop | CSV logger | heartbeat timeout pruning
```

Server tham gia các nhóm như một receiver bổ sung. Nó hiển thị metadata JOIN/LEAVE/MSG và số phiên online, đồng thời ghi CSV, nhưng không gửi lại hay chuyển tiếp gói. Khi monitor không chạy, client vẫn trao đổi multicast và unicast trực tiếp như thường.

Heartbeat gửi mỗi 5 giây; sau 15 giây không thấy heartbeat, receiver xóa phiên khỏi danh sách. Các phiên bỏ gói có UUID của chính mình. Receiver so sánh sequence lớn nhất theo từng UUID và cộng khoảng trống vào bộ đếm phòng hiện tại. Sequence đầu tiên của một người gửi không cho biết số gói đã mất trước lúc receiver tham gia; không có ACK hay retransmit.

## Mã hóa phòng

Khi người dùng nhập mật khẩu, khóa AES-256 được dẫn xuất bằng PBKDF2-HMAC-SHA-256 với 120.000 vòng và salt `BAI08-NHOM06-ROOM-<room>`. Nội dung dùng AES/GCM/NoPadding, nonce ngẫu nhiên 12 byte, tag xác thực 128 bit. Payload là nonce nối ciphertext/tag rồi mã hóa Base64. JOIN, heartbeat và metadata vẫn đọc được; chỉ payload chat được mã hóa. Salt cố định giúp máy cùng phòng và mật khẩu tạo khóa tương thích, không thay thế trao đổi khóa an toàn.

## Giới hạn và cách đo

UDP không bảo đảm giao nhận hoặc thứ tự. Bộ đếm sequence là ước lượng; gói điều khiển và heartbeat cũng dùng chung bộ đếm, nên bộ đếm đo khoảng trống gói UDP, không chỉ tin MSG. Khi đo chính thức, đặt mất gói trên máy gửi hoặc máy nhận bằng công cụ hệ điều hành, ghi số gói thực tế và không dùng tỉ lệ mô phỏng ứng dụng thay thế.
