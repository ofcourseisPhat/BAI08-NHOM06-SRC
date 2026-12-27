package vn.edu.socket.bai08.tcp;

import java.io.*;
import java.net.*;
import java.util.UUID;
import java.util.concurrent.*;
import javax.swing.*;
import java.awt.*;

public final class TcpChatClient {
    private final Socket socket;
    private final DataInputStream input;
    private final DataOutputStream output;
    private final String name;
    private final ExecutorService sender = Executors.newSingleThreadExecutor();
    private final JTextArea transcript = new JTextArea();
    private final JTextField message = new JTextField();
    private final JTextField recipient = new JTextField("*", 12);
    private final JFrame frame = new JFrame("TCP Chat — Nhóm 06");

    private TcpChatClient(Socket socket, String name) throws IOException {
        this.socket = socket;
        this.name = name;
        input = new DataInputStream(new BufferedInputStream(socket.getInputStream()));
        output = new DataOutputStream(new BufferedOutputStream(socket.getOutputStream()));
        ChatFrame.write(output, new ChatFrame.Frame(ChatFrame.LOGIN, UUID.randomUUID().toString(), name, "", ""));
    }

    private void show() {
        transcript.setEditable(false);
        transcript.setLineWrap(true);
        transcript.setWrapStyleWord(true);
        JPanel compose = new JPanel(new BorderLayout(8, 8));
        JButton send = new JButton("Gửi");
        compose.add(message, BorderLayout.CENTER);
        compose.add(send, BorderLayout.EAST);
        JPanel bottom = new JPanel(new BorderLayout(4, 4));
        JPanel address = new JPanel(new BorderLayout(8, 0));
        address.add(new JLabel("Người nhận (* = tất cả)"), BorderLayout.WEST);
        address.add(recipient, BorderLayout.CENTER);
        bottom.add(address, BorderLayout.NORTH);
        bottom.add(compose, BorderLayout.CENTER);
        frame.add(new JScrollPane(transcript), BorderLayout.CENTER);
        frame.add(bottom, BorderLayout.SOUTH);
        send.addActionListener(e -> send());
        message.addActionListener(e -> send());
        frame.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
        frame.addWindowListener(new java.awt.event.WindowAdapter() {
            @Override public void windowClosed(java.awt.event.WindowEvent e) { close(); }
        });
        frame.setSize(650, 420);
        frame.setLocationByPlatform(true);
        frame.setVisible(true);
        Thread listener = new Thread(this::listen, "tcp-chat-listener");
        listener.setDaemon(true);
        listener.start();
    }

    private void send() {
        String text = message.getText().trim();
        String to = recipient.getText().trim();
        if (text.isEmpty() || to.isEmpty()) return;
        message.setText("");
        sender.execute(() -> {
            try {
                ChatFrame.write(output, new ChatFrame.Frame(ChatFrame.TEXT, UUID.randomUUID().toString(), name, to, text));
                append("Tôi → " + to + ": " + text);
            } catch (IOException e) { append("Lỗi gửi: " + e.getMessage()); }
        });
    }

    private void listen() {
        try {
            while (!socket.isClosed()) {
                ChatFrame.Frame packet = ChatFrame.read(input);
                if (packet.command() == ChatFrame.TEXT)
                    append(packet.sender() + ": " + packet.text());
            }
        } catch (IOException e) {
            if (!socket.isClosed()) append("Đã mất kết nối với server.");
        } finally { close(); }
    }

    private void append(String line) {
        SwingUtilities.invokeLater(() -> {
            transcript.append(line + "\n");
            transcript.setCaretPosition(transcript.getDocument().getLength());
        });
    }

    private void close() {
        try { socket.close(); } catch (IOException ignored) {}
        sender.shutdownNow();
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            JTextField host = new JTextField(args.length > 0 ? args[0] : "127.0.0.1");
            JTextField port = new JTextField(args.length > 1 ? args[1] : "5060");
            JTextField name = new JTextField(args.length > 2 ? args[2] : System.getProperty("user.name"));
            Object[] fields = {"IP server", host, "Cổng", port, "Tên client", name};
            if (JOptionPane.showConfirmDialog(null, fields, "Kết nối TCP Chat", JOptionPane.OK_CANCEL_OPTION) != JOptionPane.OK_OPTION) return;
            String username = name.getText().trim();
            if (username.isEmpty()) return;
            try {
                int number = Integer.parseInt(port.getText().trim());
                String address = host.getText().trim();
                new Thread(() -> {
                    try {
                        Socket socket = new Socket();
                        socket.connect(new InetSocketAddress(address, number), 5000);
                        TcpChatClient client = new TcpChatClient(socket, username);
                        SwingUtilities.invokeLater(client::show);
                    } catch (Exception e) {
                        SwingUtilities.invokeLater(() -> JOptionPane.showMessageDialog(null, e.toString(), "Lỗi kết nối", JOptionPane.ERROR_MESSAGE));
                    }
                }, "tcp-chat-connect").start();
            } catch (NumberFormatException e) {
                JOptionPane.showMessageDialog(null, "Cổng phải là số.");
            }
        });
    }
}
