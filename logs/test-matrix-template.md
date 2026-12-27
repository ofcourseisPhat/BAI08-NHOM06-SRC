# Bảng kiểm thử BT02 — Nhóm 06

Đây là kế hoạch kiểm thử, chưa phải kết quả chạy. Ghi kết quả dự kiến trước khi chạy; sau đó điền kết quả thực tế, đạt/không đạt, người chạy và dẫn chứng. Bài yêu cầu tối thiểu 3 máy vật lý cùng mạng; nhiều phiên trên một máy chỉ là kiểm tra bổ sung.

## Môi trường

Khởi chạy `MulticastChatServer` trên một máy monitor (tuỳ chọn, không chuyển tiếp chat) và các client trên ít nhất 3 máy. Nếu monitor chạy, xác nhận JOIN/LEAVE/MSG metadata được ghi; xác nhận client vẫn chat khi monitor dừng.

| Máy | Hostname | IP LAN | Hệ điều hành | Card mạng | Phòng / phiên |
|---|---|---|---|---|---|
| A | | | | | |
| B | | | | | |
| C | | | | | |

| # | Kịch bản / lỗi | Các bước | Kết quả mong đợi | Kết quả thực tế | Đạt? | Người chạy | Dẫn chứng |
|---|---|---|---|---|---|---|---|
| TC01 | 4 phiên, 2 phòng, 3 máy | A1 và B vào phòng 1; A2 và C vào phòng 2; gửi tin ở mỗi phòng | Chỉ phiên cùng phòng thấy tin và thành viên phòng đó | Chưa chạy | | | |
| TC02 | Rời đột ngột (lỗi) | Kill tiến trình B khi đang online | B biến mất sau tối đa 15 giây từ heartbeat cuối | Chưa chạy | | | |
| TC03 | Hai phiên một máy | Mở A1 và A2 trên cùng card mạng; gửi tin từ cả hai | UUID độc lập, không hiện lại tin của chính phiên gửi | Chưa chạy | | | |
| TC04 | Tiếng Việt và ký tự đặc biệt | Gửi nội dung có dấu, emoji và ký tự `|` | Nội dung nguyên vẹn; delimiter không làm vỡ khung | Chưa chạy | | | |
| TC05 | Nhiều người gửi cùng lúc | B và C gửi đồng thời trong cùng phòng | Datagram hợp lệ hiển thị; đối chiếu sequence và thời gian | Chưa chạy | | | |
| TC06 | Nhắn riêng | Chọn một thành viên cùng phòng và gửi DM | Chỉ đúng phiên đích hiển thị DM | Chưa chạy | | | |
| TC07 | Người vào sau xin lịch sử | Gửi trên 20 tin; mở phiên mới trong cùng phòng | Phiên mới hiển thị tối đa 20 tin nhận từ thành viên phản hồi đầu tiên | Chưa chạy | | | |
| TC08 | Mật khẩu phòng | Cùng mật khẩu trên A/B; bắt gói trên Wireshark | Payload chat không đọc thành plaintext; client giải mã đúng | Chưa chạy | | | |
| TC09 | Gói sai định danh (lỗi) | Phát `X061|...` vào group và UDP 5060 | Receiver loại gói và ghi `BAD_ID_OR_FORMAT` | Chưa chạy | | | |
| TC10 | Mất gói tầng mạng | Đặt Drop/Chance 5% trên đường UDP; gửi 200 tin, chạy 3 lần | Ghi nhận sequence thiếu; tỉ lệ thực tế tính từ số gửi/nhận, không giả định bằng 5% | Chưa chạy | | | |
| TC11 | Chọn card mạng không phù hợp (lỗi) | Chọn interface không nối LAN hoặc tắt card đang dùng | Ghi nhận lỗi tham gia/không nhận; chọn lại interface LAN và chạy lại | Chưa chạy | | | |

## Đo lặp TC10

| Lần | Máy gửi | Máy nhận | Gói gửi | Gói nhận | Mất thực tế % = (gửi − nhận) / gửi × 100 | Thời lượng | Ảnh / CSV |
|---|---|---|---:|---:|---:|---:|---|
| 1 | | | | | | | |
| 2 | | | | | | | |
| 3 | | | | | | | |
| Trung bình | | | | | | | |

## Thông tin lần chạy và lệnh tham khảo

- Ngày/giờ, múi giờ và người chạy:
- JDK:
- Mạng/SSID hoặc switch; firewall:
- Ảnh mỗi máy cần thấy hostname/IP và đồng hồ hệ thống; đặt tên `TCxx-mayA.png`.
- macOS: `netstat -g` để xem multicast membership.
- Wireshark: `ip.dst == 239.255.6.1 && udp.port == 5060` (đổi địa chỉ theo phòng); IGMP: `igmp`.
- Windows clumsy trên máy cần làm mất gói: lọc UDP port 5060, bật Drop, Chance 5%; ghi tỉ lệ thực đo. Dừng clumsy sau mỗi lần chạy.
- Linux có thể dùng `tc netem` trên interface gửi; thay `en0`/`eth0` bằng card thật và xóa qdisc sau kiểm thử.
- Ứng dụng không bật mô phỏng mất gói mặc định. `-Dbai08.simulateLoss=true` chỉ dùng thử nội bộ, không dùng thay cho TC10 ở tầng mạng.
