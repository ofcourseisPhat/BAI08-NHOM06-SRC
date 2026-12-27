package vn.edu.socket.bai08.tcp;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.Base64;

final class ChatFrame {
    static final int LOGIN = 1, TEXT = 2;
    private static final int MAX_HEADER = 65536;
    record Frame(int command, String id, String sender, String receiver, String text) {}

    static synchronized void write(DataOutputStream out, Frame frame) throws IOException {
        String header = String.join("|", frame.id(), encode(frame.sender()), encode(frame.receiver()),
                "0", "false", "", "0", encode(frame.text()));
        byte[] bytes = header.getBytes(StandardCharsets.UTF_8);
        if (bytes.length > MAX_HEADER) throw new IOException("Tin nhắn quá dài");
        out.writeByte(frame.command());
        out.writeInt(bytes.length);
        out.write(bytes);
        out.flush();
    }

    static Frame read(DataInputStream in) throws IOException {
        int command = in.readUnsignedByte();
        int length = in.readInt();
        if (length < 0 || length > MAX_HEADER) throw new IOException("Invalid header length");
        byte[] bytes = new byte[length];
        in.readFully(bytes);
        String[] fields = new String(bytes, StandardCharsets.UTF_8).split("\\|", -1);
        if (fields.length != 8) throw new IOException("Invalid header");
        try {
            return new Frame(command, fields[0], decode(fields[1]), decode(fields[2]), decode(fields[7]));
        } catch (IllegalArgumentException e) {
            throw new IOException("Invalid header encoding", e);
        }
    }

    private static String encode(String value) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(value.getBytes(StandardCharsets.UTF_8));
    }
    private static String decode(String value) {
        return new String(Base64.getUrlDecoder().decode(value), StandardCharsets.UTF_8);
    }
}
