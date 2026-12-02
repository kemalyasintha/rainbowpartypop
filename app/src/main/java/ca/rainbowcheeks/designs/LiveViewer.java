package ca.rainbowcheeks.designs;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.Closeable;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;

final class LiveViewer implements Closeable {
    interface Requests {
        String list();
    }

    private final ServerSocket listener;
    private final String address;
    private final String token;
    private volatile Socket client;

    LiveViewer(InetAddress ip, byte[] page, Requests requests) throws IOException {
        byte[] secret = new byte[24];
        new SecureRandom().nextBytes(secret);
        // Hex keeps the share link compatible with older Android releases.
        StringBuilder key = new StringBuilder(secret.length * 2);
        for (byte value : secret) {
            key.append(Character.forDigit((value >> 4) & 15, 16));
            key.append(Character.forDigit(value & 15, 16));
        }
        token = key.toString();
        listener = new ServerSocket(0, 8, ip);
        address = ip.getHostAddress() + ":" + listener.getLocalPort();
        Thread worker = new Thread(() -> serve(page, requests), "Live viewer");
        worker.setDaemon(true);
        worker.start();
    }

    String link() {
        return "http://" + address + "/#" + token;
    }

    private void serve(byte[] page, Requests requests) {
        while (!listener.isClosed()) {
            try (Socket socket = listener.accept()) {
                client = socket;
                if (listener.isClosed()) return;
                socket.setSoTimeout(1600);
                handle(socket, page, requests, System.nanoTime() + 2000000000L);
            } catch (IOException exception) {
                // A disconnected or incomplete browser request can be retried at the next poll.
            } finally {
                client = null;
            }
        }
    }

    private void handle(Socket socket, byte[] page, Requests requests, long deadline) throws IOException {
        BufferedInputStream input = new BufferedInputStream(socket.getInputStream());
        String[] request = readLine(input, deadline).split(" ");
        if (request.length != 3) return;
        String host = "";
        String authorization = "";
        for (int i = 0; i < 40; i++) {
            String header = readLine(input, deadline);
            if (header.isEmpty()) break;
            int separator = header.indexOf(':');
            if (separator < 0 || i == 39) return;
            String name = header.substring(0, separator);
            String value = header.substring(separator + 1).trim();
            if (name.equalsIgnoreCase("Host")) host = value;
            if (name.equalsIgnoreCase("Authorization")) authorization = value;
        }
        OutputStream output = socket.getOutputStream();
        if (!address.equals(host) || !"GET".equals(request[0])) {
            respond(output, "400 Bad Request", "text/plain", new byte[0]);
        } else if ("/".equals(request[1])) {
            respond(output, "200 OK", "text/html; charset=utf-8", page);
        } else if ("/requests".equals(request[1])) {
            if (MessageDigest.isEqual(("Bearer " + token).getBytes(StandardCharsets.UTF_8),
                    authorization.getBytes(StandardCharsets.UTF_8))) {
                respond(output, "200 OK", "application/json; charset=utf-8",
                        requests.list().getBytes(StandardCharsets.UTF_8));
            } else {
                respond(output, "401 Unauthorized", "text/plain", new byte[0]);
            }
        } else {
            respond(output, "404 Not Found", "text/plain", new byte[0]);
        }
    }

    private String readLine(BufferedInputStream input, long deadline) throws IOException {
        ByteArrayOutputStream line = new ByteArrayOutputStream();
        while (line.size() < 4096 && System.nanoTime() < deadline) {
            int value = input.read();
            if (value < 0) break;
            if (value == '\n') return line.toString("UTF-8").trim();
            line.write(value);
        }
        throw new IOException("Incomplete HTTP header");
    }

    private void respond(OutputStream output, String status, String type, byte[] body) throws IOException {
        String headers = "HTTP/1.1 " + status + "\r\n"
                + "Content-Type: " + type + "\r\nContent-Length: " + body.length
                + "\r\nCache-Control: no-store\r\nConnection: close\r\n"
                + "X-Content-Type-Options: nosniff\r\nReferrer-Policy: no-referrer\r\n"
                + "Content-Security-Policy: default-src 'none'; style-src 'unsafe-inline'; "
                + "script-src 'unsafe-inline'; connect-src 'self'; frame-ancestors 'none'; base-uri 'none'\r\n\r\n";
        output.write(headers.getBytes(StandardCharsets.US_ASCII));
        output.write(body);
    }

    @Override
    public void close() {
        try {
            listener.close();
            Socket socket = client;
            if (socket != null) socket.close();
        } catch (IOException ignored) {
            // Stop is idempotent.
        }
    }
}
