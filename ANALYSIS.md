# Gợi ý trả lời câu hỏi phân tích BT02

## Số lần truyền và điểm lỗi tập trung

Với `N` thành viên gồm một người gửi, multicast tạo một datagram từ sender. Mạng LAN phân phối bản sao tới `N−1` máy nhận; vì vậy số bản sao nhận ở host là `N−1`, còn số lần sender gọi gửi vẫn là 1. Số frame thực trên từng link phụ thuộc topology switch/AP và không thể suy ra chỉ từ `N`.

Với chat UDP có server chuyển tiếp tối ưu, sender gửi 1 datagram tới server và server gửi tiếp `N−1` datagram unicast: tổng `N` lần gửi datagram. Nếu server relay tới cả sender thì có thể thành `N+1`, nhưng thường không cần echo về sender. Server là điểm lỗi tập trung: khi dừng, các client không thể trao đổi qua nó. Multicast BT02 không có relay trung tâm; sender rời mạng thì chỉ tin của sender đó ngừng.

## Mất gói và phát hiện / khôi phục

Tỉ lệ riêng Nhóm 06 theo đề là `5% × ((06 mod 3) + 1) = 5%`. Ở mô hình độc lập 5%, kỳ vọng trên 200 datagram là khoảng 10 gói thiếu ở mỗi receiver; xác suất có ít nhất một gói mất là `1 − 0,95^200`, xấp xỉ 99,996%. Đây là ước lượng lý thuyết, không phải kết quả đo. Mất heartbeat cũng có thể làm thành viên bị xóa nhầm nếu mất liên tục quá 15 giây.

Client hiện dùng sequence theo từng UUID để phát hiện khoảng trống khi có datagram mới đến. Vì JOIN, MSG, HEARTBEAT và các gói điều khiển dùng chung sequence, bộ đếm chỉ ước lượng tổng datagram thiếu; sequence trước lần đầu nhìn thấy sender không biết được. Chạy TC10 bằng công cụ ở tầng mạng, đọc CSV `packets-*.csv`, đếm SEND/RECV theo session và type, rồi tính `(gửi − nhận) / gửi × 100`; chạy ít nhất ba lần và ghi kết quả thật vào bảng kiểm thử.

Một hướng khôi phục là sender giữ ring buffer các gói MSG gần đây. Receiver phát NACK unicast chứa các dải sequence thiếu tới IP:cổng sender đã quảng bá trong JOIN. Sender xác thực yêu cầu trong cùng phòng rồi gửi bù các gói unicast; receiver khử trùng theo `(sessionUUID, sequence)`. NACK cần backoff ngẫu nhiên để nhiều receiver không đồng thời tạo đợt yêu cầu lớn. Phiên bản hiện tại phát hiện khoảng trống nhưng chưa triển khai NACK/retransmit; cần ghi rõ đây là phần đề xuất, không phải chức năng đã đo.

## Dữ liệu cần nhóm tự bổ sung

- Tỉ lệ mất gói thực tế của TC10 cho ba lần chạy và giá trị trung bình.
- Số máy, card mạng, điều kiện LAN, thời gian gửi và số datagram gửi/nhận.
- Ảnh Wireshark hoặc log chứng minh payload mã hóa và kết quả demo trên tối thiểu ba máy.
