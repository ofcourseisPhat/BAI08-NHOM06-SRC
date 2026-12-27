package vn.edu.socket.bai08.tcp;

import java.io.*;
import java.net.*;
import java.util.concurrent.*;

public final class TcpChatServer {
    private final ConcurrentMap<String, DataOutputStream> clients = new ConcurrentHashMap<>();
    private final ExecutorService workers = Executors.newCachedThreadPool();

    private void handle(Socket socket) {
        String name = null;
        DataOutputStream output = null;
        try (socket) {
            DataInputStream input = new DataInputStream(new BufferedInputStream(socket.getInputStream()));
            output = new DataOutputStream(new BufferedOutputStream(socket.getOutputStream()));
            ChatFrame.Frame login = ChatFrame.read(input);
            if (login.command() != ChatFrame.LOGIN || login.sender().isBlank() || login.sender().equals("*"))
                throw new IOException("Tên đăng nhập không hợp lệ");
            name = login.sender();
            if (clients.putIfAbsent(name, output) != null) {
                name = null;
                ChatFrame.write(output, new ChatFrame.Frame(ChatFrame.TEXT, "", "Server", "", "Tên đã được sử dụng. Hãy kết nối lại với tên khác."));
                throw new IOException("Tên đã được sử dụng");
            }
            System.out.println("Đã kết nối: " + name);
            while (true) {
                ChatFrame.Frame frame = ChatFrame.read(input);
                if (frame.command() != ChatFrame.TEXT) continue;
                ChatFrame.Frame message = new ChatFrame.Frame(ChatFrame.TEXT, frame.id(), name, frame.receiver(), frame.text());
                if ("*".equals(frame.receiver())) {
                    for (var entry : clients.entrySet()) {
                        if (!entry.getKey().equals(name)) deliver(entry.getKey(), entry.getValue(), message);
                    }
                } else {
                    DataOutputStream recipient = clients.get(frame.receiver());
                    if (recipient != null) deliver(frame.receiver(), recipient, message);
                    else {
                        System.out.println("Không tìm thấy người nhận: " + frame.receiver());
                        deliver(name, output, new ChatFrame.Frame(ChatFrame.TEXT, "", "Server", name,
                                "Không tìm thấy người nhận: " + frame.receiver()));
                    }
                }
                System.out.println(name + " -> " + frame.receiver() + ": " + frame.text());
            }
        } catch (EOFException e) {
            // Client disconnected.
        } catch (IOException e) {
            System.err.println("Kết nối kết thúc: " + e.getMessage());
        } finally {
            if (name != null && output != null) clients.remove(name, output);
        }
    }

    private void deliver(String name, DataOutputStream output, ChatFrame.Frame frame) {
        try {
            ChatFrame.write(output, frame);
        } catch (IOException e) {
            clients.remove(name, output);
            System.err.println("Không gửi được tới " + name + ": " + e.getMessage());
        }
    }

    public static void main(String[] args) throws IOException {
        int port = args.length > 0 ? Integer.parseInt(args[0]) : 5060;
        TcpChatServer server = new TcpChatServer();
        try (ServerSocket listener = new ServerSocket(port)) {
            System.out.println("TCP chat server đang nghe cổng " + port);
            while (true) {
                Socket client = listener.accept();
                server.workers.execute(() -> server.handle(client));
            }
        } finally {
            server.workers.shutdownNow();
        }
    }
}
