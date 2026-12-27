package vn.edu.socket.bai08.client;

import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;
import javax.swing.*;
import java.awt.*;
import java.awt.event.*;
import java.net.*;
import java.nio.channels.DatagramChannel;
import java.nio.channels.MembershipKey;
import java.net.StandardProtocolFamily;
import java.net.StandardSocketOptions;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.SecureRandom;
import java.util.*;
import java.util.List;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.io.BufferedWriter;

/** Group 06 room chat using only Java SE multicast and UDP APIs. */
public final class MulticastChatClient {
    static final String ID = "M061";
    static final int PORT = 5060;
    static final String[] ROOMS = {"239.255.6.1", "239.255.6.2"};
    static final int LOSS_PERCENT = 5 * ((6 % 3) + 1);
    static final boolean SIMULATE_LOSS = Boolean.getBoolean("bai08.simulateLoss");
    static final long MEMBER_TIMEOUT_MS = 15_000;
    static final SecureRandom RANDOM = new SecureRandom();

    private final String name;
    private final String room;
    private final String roomAddress;
    private final String password;
    private final UUID session = UUID.randomUUID();
    private final AtomicLong sequence = new AtomicLong();
    private final AtomicReference<UUID> pendingHistoryRequest = new AtomicReference<>();
    private final Map<UUID, ScheduledFuture<?>> pendingHistoryReplies = new ConcurrentHashMap<>();
    private final Map<UUID, Member> members = new ConcurrentHashMap<>();
    private final Map<UUID, Long> lastSequences = new ConcurrentHashMap<>();
    private final java.util.concurrent.atomic.LongAdder missingPackets = new java.util.concurrent.atomic.LongAdder();
    private final Deque<ChatMessage> history = new ConcurrentLinkedDeque<>();
    private final Set<String> directSeen = ConcurrentHashMap.newKeySet();
    private final DatagramSocket unicast;
    private final DatagramSocket multicast;
    private final MembershipKey membership;
    private final BufferedWriter packetCsv;
    private final String hostName;
    private final String localIp;
    private final InetAddress group;
    private volatile boolean running = true;
    private JFrame frame;
    private JTextArea transcript;
    private DefaultListModel<String> memberModel;
    private JTextField input;
    private JComboBox<String> target;
    private JLabel status;
    private ScheduledExecutorService heartbeat;

    private record Member(String name, InetAddress ip, int port, long seenAt) {}
    private record ChatMessage(UUID sender, String name, long seq, long time, String text) {}

    private MulticastChatClient(String name, String room, String password, NetworkInterface nic) throws Exception {
        this.name = name; this.room = room; this.password = password;
        this.roomAddress = ROOMS[Integer.parseInt(room) - 1]; this.group = InetAddress.getByName(roomAddress);
        this.unicast = new DatagramSocket(0);
        DatagramChannel channel = DatagramChannel.open(StandardProtocolFamily.INET);
        channel.setOption(StandardSocketOptions.SO_REUSEADDR, true);
        channel.setOption(StandardSocketOptions.IP_MULTICAST_IF, nic);
        channel.setOption(StandardSocketOptions.IP_MULTICAST_TTL, 1);
        channel.bind(new InetSocketAddress(PORT));
        this.membership = channel.join(group, nic);
        this.multicast = channel.socket();
        this.hostName = InetAddress.getLocalHost().getHostName();
        this.localIp = Collections.list(nic.getInetAddresses()).stream().filter(a -> a instanceof Inet4Address && !a.isLoopbackAddress()).findFirst().orElseThrow().getHostAddress();
        Path logs = Path.of("logs"); Files.createDirectories(logs);
        this.packetCsv = Files.newBufferedWriter(logs.resolve("packets-" + hostName.replaceAll("[^A-Za-z0-9._-]", "_") + "-" + session.toString().substring(0, 8) + ".csv"), StandardCharsets.UTF_8, StandardOpenOption.CREATE_NEW);
        packetCsv.write("host,ip,room,session_uuid,seq,send_ms,recv_ms,type,direction,peer_ip"); packetCsv.newLine(); packetCsv.flush();
        members.put(session, new Member(name, InetAddress.getByName(localIp), unicast.getLocalPort(), System.currentTimeMillis()));
    }

    private void start() {
        buildUi();
        heartbeat = Executors.newSingleThreadScheduledExecutor(r -> { Thread t = new Thread(r, "heartbeat"); t.setDaemon(true); return t; });
        Thread listener = new Thread(this::receiveLoop, "multicast-receiver"); listener.setDaemon(true); listener.start();
        Thread directListener = new Thread(this::unicastLoop, "unicast-receiver"); directListener.setDaemon(true); directListener.start();
        heartbeat.scheduleAtFixedRate(() -> send("HEARTBEAT", "", ""), 0, 5, TimeUnit.SECONDS);
        heartbeat.scheduleAtFixedRate(this::pruneMembers, 1, 1, TimeUnit.SECONDS);
        send("JOIN", "", "");
        UUID historyRequest = UUID.randomUUID();
        pendingHistoryRequest.set(historyRequest);
        send("HISTORY_REQ", historyRequest.toString(), "");
    }

    private void buildUi() {
        frame = new JFrame("Bài 08 · Chat multicast · Nhóm 06 · Phòng " + room);
        frame.setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
        frame.addWindowListener(new WindowAdapter() { @Override public void windowClosing(WindowEvent e) { close(); } });
        transcript = new JTextArea(); transcript.setEditable(false); transcript.setLineWrap(true); transcript.setWrapStyleWord(true);
        transcript.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 14));
        memberModel = new DefaultListModel<>(); JList<String> memberList = new JList<>(memberModel);
        memberList.setBorder(BorderFactory.createTitledBorder("Thành viên online")); memberList.setPreferredSize(new Dimension(190, 300));
        input = new JTextField(); JButton sendButton = new JButton("Gửi nhóm");
        target = new JComboBox<>(); target.addItem("Nhắn riêng: chọn thành viên");
        JPanel compose = new JPanel(new BorderLayout(8, 8)); compose.add(target, BorderLayout.WEST); compose.add(input, BorderLayout.CENTER); compose.add(sendButton, BorderLayout.EAST);
        status = new JLabel(statusText());
        frame.add(new JScrollPane(transcript), BorderLayout.CENTER); frame.add(memberList, BorderLayout.EAST);
        JPanel bottom = new JPanel(new BorderLayout(4, 4)); bottom.add(compose, BorderLayout.CENTER); bottom.add(status, BorderLayout.SOUTH); frame.add(bottom, BorderLayout.SOUTH);
        sendButton.addActionListener(e -> sendFromUi()); input.addActionListener(e -> sendFromUi());
        frame.setSize(850, 520); frame.setLocationByPlatform(true); frame.setVisible(true);
    }

    private void sendFromUi() {
        String text = input.getText().trim(); if (text.isEmpty()) return;
        int selected = target.getSelectedIndex();
        if (selected > 0) {
            String label = (String) target.getSelectedItem(); UUID id = UUID.fromString(label.substring(label.indexOf('[') + 1, label.indexOf(']')));
            Member member = members.get(id); if (member != null) sendDirect(member, text);
        } else send("MSG", text, "");
        input.setText("");
    }

    private void receiveLoop() {
        byte[] buf = new byte[8192];
        while (running) try {
            DatagramPacket p = new DatagramPacket(buf, buf.length); multicast.receive(p);
            String packet = new String(p.getData(), p.getOffset(), p.getLength(), StandardCharsets.UTF_8);
            if (SIMULATE_LOSS && ThreadLocalRandom.current().nextInt(100) < LOSS_PERCENT) { log("SIMULATED_DROP", p.getAddress().getHostAddress()); continue; }
            handleMulticast(packet, p.getAddress());
        } catch (SocketException e) { if (running) log("SOCKET_ERROR", e.toString()); }
          catch (Exception e) { log("BAD_PACKET", e.toString()); }
    }

    private void handleMulticast(String packet, InetAddress source) {
        String[] f = packet.split("\\|", 10);
        if (f.length < 9 || !ID.equals(f[0])) { log("BAD_ID_OR_FORMAT", source.getHostAddress()); return; }
        if (!room.equals(f[1])) return;
        try {
            String type=f[2]; UUID sender=UUID.fromString(f[3]); String senderName=decode(f[4]); int port=Integer.parseInt(f[5]); long seq=Long.parseLong(f[6]); long time=Long.parseLong(f[7]);
            recordPacket(sender, seq, time, type, "RECV", source.getHostAddress());
            if (sender.equals(session)) return;
            lastSequences.compute(sender,(id,last)->{if(last!=null&&seq>last+1)missingPackets.add(seq-last-1);return last==null?seq:Math.max(last,seq);});
            SwingUtilities.invokeLater(()->{if(status!=null)status.setText(statusText());});
            members.put(sender, new Member(senderName, source, port, System.currentTimeMillis())); updateMembers();
            if (type.equals("JOIN")) { addLine("• " + senderName + " tham gia phòng " + room); return; }
            if (type.equals("LEAVE")) { members.remove(sender); updateMembers(); addLine("• " + senderName + " đã rời phòng"); return; }
            if (type.equals("HISTORY_REQ")) {
                UUID requestId = UUID.fromString(decrypt(decode(f[8])));
                long delay = ThreadLocalRandom.current().nextLong(150, 901);
                ScheduledFuture<?> task = heartbeat.schedule(() -> {
                    if (pendingHistoryReplies.remove(requestId) != null) {
                        send("HISTORY_CLAIM", requestId.toString(), "");
                        replyHistory(source, port, requestId);
                    }
                }, delay, TimeUnit.MILLISECONDS);
                ScheduledFuture<?> previous = pendingHistoryReplies.putIfAbsent(requestId, task);
                if (previous != null) task.cancel(false);
                return;
            }
            if (type.equals("HISTORY_CLAIM")) {
                UUID requestId = UUID.fromString(decrypt(decode(f[8])));
                ScheduledFuture<?> pending = pendingHistoryReplies.remove(requestId);
                if (pending != null) pending.cancel(false);
                return;
            }
            if (type.equals("HEARTBEAT")) return;
            String body;
            try { body = decrypt(decode(f[8])); }
            catch (Exception e) { addLine("[Không giải mã được gói từ " + senderName + ": kiểm tra mật khẩu phòng trên các máy]"); log("DECRYPT_FAILED", senderName + " " + e); return; }
            if (type.equals("MSG")) { ChatMessage msg=new ChatMessage(sender,senderName,seq,time,body); remember(msg); addLine(String.format("[%s] %s: %s", new java.util.Date(time), senderName, body)); }
            else if (type.equals("HISTORY")) { addLine("— Lịch sử gần đây từ " + senderName + " —"); for (String line:body.split("\\n")) if(!line.isBlank()) addLine(line); }
        } catch (Exception e) { log("BAD_PACKET", e.toString()); }
    }

    private void unicastLoop() {
        byte[] buf=new byte[8192];
        while(running) try { DatagramPacket p=new DatagramPacket(buf,buf.length); unicast.receive(p); String packet=new String(p.getData(),p.getOffset(),p.getLength(),StandardCharsets.UTF_8); handleDirect(packet,p.getAddress()); }
        catch(SocketException e){if(running)log("UNICAST_ERROR",e.toString());} catch(Exception e){log("BAD_DIRECT",e.toString());}
    }

    private void handleDirect(String packet, InetAddress source) {
        String[] f=packet.split("\\|",10);
        if(f.length<9||!ID.equals(f[0])) {log("BAD_ID_OR_FORMAT",source.getHostAddress());return;}
        try {
            if(!room.equals(f[1]))return;
            if("HISTORY".equals(f[2])) {
                recordPacket(UUID.fromString(f[3]),Long.parseLong(f[6]),Long.parseLong(f[7]),"HISTORY","RECV",source.getHostAddress());
                String sender=decode(f[4]); String response=decrypt(decode(f[8])); int separator=response.indexOf('\n');
                if(separator<0)return; UUID requestId=UUID.fromString(response.substring(0,separator));
                if(!pendingHistoryRequest.compareAndSet(requestId,null))return;
                String body=response.substring(separator+1); addLine("— Lịch sử gần đây từ "+sender+" —"); for(String line:body.split("\\n"))if(!line.isBlank())addLine(line); return;
            }
            if(!"DM".equals(f[2]))return;
            UUID from=UUID.fromString(f[3]), to=UUID.fromString(f[4]); if(!to.equals(session))return;
            recordPacket(from,Long.parseLong(f[5]),System.currentTimeMillis(),"DM","RECV",source.getHostAddress());
            String key=from+":"+f[5]; if(!directSeen.add(key))return;
            addLine("[Riêng] "+decode(f[6])+": "+decrypt(decode(f[8])));
        } catch(Exception e){log("BAD_DIRECT",e.toString());}
    }

    private void send(String type, String text, String unused) {
        try { long seq=sequence.incrementAndGet(), now=System.currentTimeMillis(); String payload=encode(encrypt(text));
            String packet=String.join("|",ID,room,type,session.toString(),encode(name),Integer.toString(unicast.getLocalPort()),Long.toString(seq),Long.toString(now),payload);
            byte[] bytes=packet.getBytes(StandardCharsets.UTF_8); multicast.send(new DatagramPacket(bytes,bytes.length,group,PORT)); recordPacket(session,seq,now,type,"SEND",roomAddress);
            if("MSG".equals(type)){ChatMessage msg=new ChatMessage(session,name,seq,now,text);remember(msg);addLine(String.format("[%s] Tôi: %s",new java.util.Date(now),text));}
        } catch(Exception e){addLine("[Lỗi gửi] "+e.getMessage());}
    }

    private void sendDirect(Member recipient,String text) {
        try { UUID recipientId=members.entrySet().stream().filter(e->e.getValue()==recipient).map(Map.Entry::getKey).findFirst().orElseThrow(); long seq=sequence.incrementAndGet(); String packet=String.join("|",ID,room,"DM",session.toString(),recipientId.toString(),Long.toString(seq),encode(name),encode(Integer.toString(recipient.port())),encode(encrypt(text)));
            byte[] b=packet.getBytes(StandardCharsets.UTF_8); unicast.send(new DatagramPacket(b,b.length,recipient.ip(),recipient.port())); recordPacket(session,seq,System.currentTimeMillis(),"DM","SEND",recipient.ip().getHostAddress()); addLine("[Riêng → "+recipient.name()+"] Tôi: "+text);
        } catch(Exception e){addLine("[Lỗi nhắn riêng] "+e.getMessage());}
    }

    private void replyHistory(InetAddress address,int port,UUID requestId) {
        try { List<String> lines=new ArrayList<>(); for(ChatMessage m:history) lines.add(String.format("[%s] %s: %s",new java.util.Date(m.time()),m.name(),m.text())); String body=requestId+"\n"+String.join("\n",lines);
            String packet=String.join("|",ID,room,"HISTORY",session.toString(),encode(name),Integer.toString(unicast.getLocalPort()),Long.toString(sequence.incrementAndGet()),Long.toString(System.currentTimeMillis()),encode(encrypt(body)));
            byte[] b=packet.getBytes(StandardCharsets.UTF_8); unicast.send(new DatagramPacket(b,b.length,address,port)); recordPacket(session,sequence.get(),System.currentTimeMillis(),"HISTORY","SEND",address.getHostAddress());
        } catch(Exception e){log("HISTORY_REPLY_ERROR",e.toString());}
    }

    private void remember(ChatMessage m){ history.addLast(m); while(history.size()>20) history.pollFirst(); }
    private void pruneMembers(){long now=System.currentTimeMillis();members.entrySet().removeIf(e->!e.getKey().equals(session)&&now-e.getValue().seenAt()>MEMBER_TIMEOUT_MS);updateMembers();}
    private void updateMembers() {
        SwingUtilities.invokeLater(() -> {
            if (memberModel == null) return;
            Object selected = target.getSelectedItem();
            memberModel.clear();
            target.removeAllItems();
            target.addItem("Nhắn riêng: chọn thành viên");
            members.entrySet().stream()
                    .sorted(Comparator.comparing(e -> e.getValue().name(), String.CASE_INSENSITIVE_ORDER))
                    .forEach(entry -> {
                        Member m = entry.getValue();
                        memberModel.addElement(m.name() + " · " + m.ip().getHostAddress());
                        if (!entry.getKey().equals(session)) target.addItem(m.name() + " [" + entry.getKey() + "]");
                    });
            if (selected != null) {
                for (int i = 0; i < target.getItemCount(); i++) {
                    if (selected.equals(target.getItemAt(i))) {
                        target.setSelectedIndex(i);
                        break;
                    }
                }
            }
        });
    }
    private void addLine(String s){SwingUtilities.invokeLater(()->{if(transcript!=null){transcript.append(s+"\n");transcript.setCaretPosition(transcript.getDocument().getLength());}});}
    private synchronized void recordPacket(UUID packetSession,long seq,long sentAt,String type,String direction,String peer){try{packetCsv.write(csv(hostName)+","+csv(localIp)+","+room+","+packetSession+","+seq+","+sentAt+","+(direction.equals("RECV")?System.currentTimeMillis():"")+","+type+","+direction+","+csv(peer));packetCsv.newLine();packetCsv.flush();}catch(Exception e){log("CSV_LOG_ERROR",e.toString());}}
    private static String csv(String s){return "\""+s.replace("\"","\"\"")+"\"";}
    private String statusText(){return "Nhóm 06 · "+roomAddress+":"+PORT+" · TTL=1 · AES="+(password.isBlank()?"off":"on")+" · loss app="+(SIMULATE_LOSS?LOSS_PERCENT+"%":"off")+" · thiếu theo sequence: "+missingPackets.sum();}
    private static String encode(String s){return Base64.getUrlEncoder().withoutPadding().encodeToString(s.getBytes(StandardCharsets.UTF_8));}
    private static String decode(String s){return new String(Base64.getUrlDecoder().decode(s),StandardCharsets.UTF_8);}
    private String encrypt(String text)throws Exception{if(password.isBlank())return text;byte[] nonce=new byte[12];RANDOM.nextBytes(nonce);Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.ENCRYPT_MODE,key(),new GCMParameterSpec(128,nonce));byte[] encrypted=c.doFinal(text.getBytes(StandardCharsets.UTF_8));ByteBuffer b=ByteBuffer.allocate(nonce.length+encrypted.length);b.put(nonce).put(encrypted);return Base64.getEncoder().encodeToString(b.array());}
    private String decrypt(String text)throws Exception{if(password.isBlank())return text;byte[] all=Base64.getDecoder().decode(text);byte[] nonce=Arrays.copyOfRange(all,0,12),data=Arrays.copyOfRange(all,12,all.length);Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.DECRYPT_MODE,key(),new GCMParameterSpec(128,nonce));return new String(c.doFinal(data),StandardCharsets.UTF_8);}
    private SecretKey key()throws Exception{PBEKeySpec spec=new PBEKeySpec(password.toCharArray(),("BAI08-NHOM06-ROOM-"+room).getBytes(StandardCharsets.UTF_8),120_000,256);byte[] raw=SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();spec.clearPassword();return new SecretKeySpec(raw,"AES");}
    private static void log(String type,String detail){System.err.printf("%s %s %s%n",new java.util.Date(),type,detail);}
    private void close(){if(!running)return;send("LEAVE","","");running=false;if(heartbeat!=null)heartbeat.shutdownNow();try{membership.drop();}catch(Exception ignored){}multicast.close();unicast.close();try{packetCsv.close();}catch(Exception ignored){}frame.dispose();}

    private static List<NetworkInterface> interfaces() throws SocketException {List<NetworkInterface> out=new ArrayList<>();Enumeration<NetworkInterface> all=NetworkInterface.getNetworkInterfaces();while(all.hasMoreElements()){NetworkInterface n=all.nextElement();try{boolean ipv4=Collections.list(n.getInetAddresses()).stream().anyMatch(a->a instanceof Inet4Address&&!a.isLoopbackAddress()&&!a.isLinkLocalAddress());if(n.isUp()&&!n.isLoopback()&&n.supportsMulticast()&&ipv4)out.add(n);}catch(SocketException ignored){}}return out;}
    public static void main(String[] args){SwingUtilities.invokeLater(()->{try{List<NetworkInterface> nics=interfaces();if(nics.isEmpty())throw new IllegalStateException("Không tìm thấy card mạng hỗ trợ multicast.");String[] choices=nics.stream().map(n->n.getName()+" — "+n.getDisplayName()).toArray(String[]::new);
        JTextField user=new JTextField(System.getProperty("user.name","user"));JComboBox<String> room=new JComboBox<>(new String[]{"Phòng 1 — 239.255.6.1","Phòng 2 — 239.255.6.2"});JComboBox<String> nic=new JComboBox<>(choices);JPasswordField pass=new JPasswordField();Object[] fields={"Tên hiển thị",user,"Phòng",room,"Card mạng",nic,"Mật khẩu phòng (để trống nếu không dùng)",pass};if(JOptionPane.showConfirmDialog(null,fields,"Tham gia chat multicast nhóm 06",JOptionPane.OK_CANCEL_OPTION)!=JOptionPane.OK_OPTION)return;
        int r=room.getSelectedIndex()+1;MulticastChatClient app=new MulticastChatClient(user.getText().trim(),Integer.toString(r),new String(pass.getPassword()),nics.get(nic.getSelectedIndex()));app.start();
    }catch(Exception e){JOptionPane.showMessageDialog(null,e.toString(),"Không thể khởi chạy",JOptionPane.ERROR_MESSAGE);e.printStackTrace();}});}
}
