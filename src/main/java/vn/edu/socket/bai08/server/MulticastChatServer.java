package vn.edu.socket.bai08.server;

import java.io.BufferedWriter;
import java.io.IOException;
import java.net.*;
import java.nio.ByteBuffer;
import java.nio.channels.DatagramChannel;
import java.nio.channels.MembershipKey;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** Read-only room monitor. Chat clients exchange all chat data directly over multicast. */
public final class MulticastChatServer implements AutoCloseable {
    private static final String ID = "M061";
    private static final int PORT = 5060;
    private static final String[] GROUPS = {"239.255.6.1", "239.255.6.2"};
    private static final long TIMEOUT_MS = 15_000;

    private record Participant(UUID session, int room, String name, InetAddress ip, int replyPort, long lastSeen) {}

    private final NetworkInterface networkInterface;
    private final DatagramChannel channel;
    private final MembershipKey[] memberships = new MembershipKey[GROUPS.length];
    private final Map<UUID, Participant> participants = new ConcurrentHashMap<>();
    private final BufferedWriter csv;
    private volatile boolean running = true;

    private MulticastChatServer(NetworkInterface networkInterface) throws IOException {
        this.networkInterface = networkInterface;
        Path logs = Path.of("logs");
        Files.createDirectories(logs);
        String host = InetAddress.getLocalHost().getHostName().replaceAll("[^A-Za-z0-9._-]", "_");
        csv = Files.newBufferedWriter(logs.resolve("server-" + host + "-" + System.currentTimeMillis() + ".csv"),
                StandardCharsets.UTF_8, StandardOpenOption.CREATE_NEW);
        csv.write("recv_ms,room,type,session_uuid,name,source_ip,reply_port,sequence");
        csv.newLine();
        csv.flush();

        channel = DatagramChannel.open(StandardProtocolFamily.INET);
        channel.setOption(StandardSocketOptions.SO_REUSEADDR, true);
        channel.setOption(StandardSocketOptions.IP_MULTICAST_IF, networkInterface);
        channel.bind(new InetSocketAddress(PORT));
        for (int i = 0; i < GROUPS.length; i++) memberships[i] = channel.join(InetAddress.getByName(GROUPS[i]), networkInterface);
    }

    private void run() throws IOException {
        System.out.printf("BAI08 multicast monitor — Nhóm 06%nInterface: %s (%s)%nListening to %s:%d and %s:%d%n",
                networkInterface.getName(), networkInterface.getDisplayName(), GROUPS[0], PORT, GROUPS[1], PORT);
        System.out.println("Read-only monitor: clients send chat directly; server does not forward messages.");
        byte[] buffer = new byte[8192];
        while (running) {
            DatagramPacket packet = new DatagramPacket(buffer, buffer.length);
            channel.socket().receive(packet);
            String raw = new String(packet.getData(), packet.getOffset(), packet.getLength(), StandardCharsets.UTF_8);
            handle(raw, packet.getAddress());
        }
    }

    private void handle(String raw, InetAddress source) {
        String[] fields = raw.split("\\|", 10);
        if (fields.length < 9 || !ID.equals(fields[0])) {
            System.err.printf("%s drop invalid id/format from %s%n", new Date(), source.getHostAddress());
            return;
        }
        try {
            int room = Integer.parseInt(fields[1]);
            if (room < 1 || room > GROUPS.length) return;
            String type = fields[2];
            UUID session = UUID.fromString(fields[3]);
            String name = new String(Base64.getUrlDecoder().decode(fields[4]), StandardCharsets.UTF_8);
            int replyPort = Integer.parseInt(fields[5]);
            long sequence = Long.parseLong(fields[6]);
            long now = System.currentTimeMillis();
            if (type.equals("LEAVE")) participants.remove(session);
            else participants.put(session, new Participant(session, room, name, source, replyPort, now));
            record(now, room, type, session, name, source, replyPort, sequence);
            if (type.equals("JOIN")) System.out.printf("[%s] + room %d: %s (%s:%d)%n", new Date(now), room, name, source.getHostAddress(), replyPort);
            else if (type.equals("LEAVE")) System.out.printf("[%s] - room %d: %s%n", new Date(now), room, name);
            else if (type.equals("MSG")) System.out.printf("[%s] room %d message metadata: %s seq=%d%n", new Date(now), room, name, sequence);
            else if (type.equals("HEARTBEAT")) pruneAndPrint(now);
        } catch (RuntimeException e) {
            System.err.printf("%s drop malformed packet from %s: %s%n", new Date(), source.getHostAddress(), e.getMessage());
        }
    }

    private synchronized void record(long now, int room, String type, UUID session, String name, InetAddress source, int port, long sequence) {
        try {
            csv.write(now + "," + room + "," + type + "," + session + "," + quote(name) + "," + source.getHostAddress() + "," + port + "," + sequence);
            csv.newLine();
            csv.flush();
        } catch (IOException e) { System.err.println("CSV log failed: " + e.getMessage()); }
    }

    private void pruneAndPrint(long now) {
        participants.entrySet().removeIf(e -> now - e.getValue().lastSeen() > TIMEOUT_MS);
        long room1 = participants.values().stream().filter(p -> p.room() == 1).count();
        long room2 = participants.values().stream().filter(p -> p.room() == 2).count();
        System.out.printf("Online: room 1=%d, room 2=%d%n", room1, room2);
    }

    private static String quote(String text) { return "\"" + text.replace("\"", "\"\"") + "\""; }

    private static List<NetworkInterface> interfaces() throws SocketException {
        List<NetworkInterface> result = new ArrayList<>();
        Enumeration<NetworkInterface> all = NetworkInterface.getNetworkInterfaces();
        while (all.hasMoreElements()) {
            NetworkInterface nic = all.nextElement();
            try {
                boolean ipv4 = Collections.list(nic.getInetAddresses()).stream()
                        .anyMatch(a -> a instanceof Inet4Address && !a.isLoopbackAddress() && !a.isLinkLocalAddress());
                if (nic.isUp() && nic.supportsMulticast() && !nic.isLoopback() && ipv4) result.add(nic);
            } catch (SocketException ignored) { }
        }
        return result;
    }

    @Override public void close() {
        running = false;
        for (MembershipKey key : memberships) if (key != null) key.drop();
        try { channel.close(); } catch (IOException ignored) { }
        try { csv.close(); } catch (IOException ignored) { }
    }

    public static void main(String[] args) throws Exception {
        List<NetworkInterface> available = interfaces();
        if (args.length > 0 && args[0].equals("--list")) {
            available.forEach(n -> System.out.println(n.getName() + " — " + n.getDisplayName()));
            return;
        }
        if (available.isEmpty()) throw new IllegalStateException("No active IPv4 multicast interface found.");
        NetworkInterface selected = available.stream()
                .filter(n -> args.length > 0 && n.getName().equals(args[0]))
                .findFirst().orElse(available.get(0));
        MulticastChatServer server = new MulticastChatServer(selected);
        Runtime.getRuntime().addShutdownHook(new Thread(server::close, "multicast-server-shutdown"));
        server.run();
    }
}
