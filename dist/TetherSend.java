// TetherSend - ANA DROP TETHER, the sketch side (Processing 1.5.1, plain Java 6).
//
// Add this file to any sketch folder as a tab. The sketch keeps doing what it does; two lines send
// its pictures to phones running the GlimbTether presenter:
//
//   TetherSend tether;                                   // with the other globals
//   tether = new TetherSend(7777);                       // in setup()
//   img.loadPixels();                                     // wherever the sketch has a picture ready:
//   tether.send(img.pixels, img.width, img.height, "anything to show");
//
// The phone connects over a USB cable (ANA DROP's TETHER sets up adb reverse), Wi-Fi, LAN or Tailscale.
// Each frame goes as a PNG with its notes after the IEND chunk (pngmesh-style), newest frame only:
// a slow phone never slows the sketch down.
// Touches from the phone: tether.nextEvent(): "down x y", "move x y", "up x y" (x, y = 0..1 across the picture).
// tether.jpeg(0.85) for live, smooth frames (much faster to make than PNG); PNG (the default) is pixel-exact.
import java.awt.image.BufferedImage;
import java.io.*;
import java.net.*;
import java.util.*;
import javax.imageio.ImageIO;

public class TetherSend {

  public final int port;
  private ServerSocket server;
  private final List<Socket> phones = Collections.synchronizedList(new ArrayList<Socket>());
  private final LinkedList<String> events = new LinkedList<String>();
  private byte[] pending;                                 // the newest frame waiting to go (older ones are dropped)
  private final Object lock = new Object();
  public volatile int sent = 0, dropped = 0;
  public volatile String status = "starting";
  private volatile float jpegQuality = -1;                // < 0: PNG

  /** Live mode: frames as JPEG at this quality (0..1). About 10x faster to make than PNG at 1312 x 960. */
  public void jpeg(float quality) {
    jpegQuality = quality;
  }

  public TetherSend(int port) {
    this.port = port;
    try {
      server = new ServerSocket(port);
      status = "waiting for a phone on port " + port;
    } catch (IOException e) {
      status = "port " + port + " is busy: " + e.getMessage();
      System.err.println("TETHER: " + status);
      return;
    }
    Thread accept = new Thread(new Runnable() {
      public void run() {
        while (true) {
          try {
            final Socket s = server.accept();
            s.setTcpNoDelay(true);
            phones.add(s);
            status = phones.size() + " phone(s) connected";
            System.out.println("TETHER: phone connected from " + s.getInetAddress().getHostAddress());
            Thread in = new Thread(new Runnable() {
              public void run() { listen(s); }
            }, "tether-in");
            in.setDaemon(true);
            in.start();
          } catch (IOException e) {
            return;
          }
        }
      }
    }, "tether-accept");
    accept.setDaemon(true);
    accept.start();
    Thread out = new Thread(new Runnable() {
      public void run() { sendLoop(); }
    }, "tether-out");
    out.setDaemon(true);
    out.start();
    System.out.println("TETHER: " + status);
  }

  /** Send these pixels (ARGB, w x h, as in PImage.pixels) and a note to every connected phone. Returns at once. */
  public void send(int[] pixels, int w, int h, String note) {
    if (pixels == null || phones.isEmpty()) return;
    int[] px = new int[w * h];
    System.arraycopy(pixels, 0, px, 0, px.length);
    final BufferedImage bi = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
    bi.setRGB(0, 0, w, h, px, 0, w);
    final String meta = "w=" + w + "\nh=" + h + "\nnote=" + (note == null ? "" : note.replace('\n', ' ')) + "\n";
    synchronized (lock) {
      if (pending != null) dropped++;
      pending = encode(bi, meta, jpegQuality);
      lock.notifyAll();
    }
  }

  /** The next touch from a phone ("down x y", "move x y", "up x y"; x, y = 0..1 across the picture), or null. */
  public String nextEvent() {
    synchronized (events) {
      return events.isEmpty() ? null : events.removeFirst();
    }
  }

  public int phones() {
    return phones.size();
  }

  // ------------------------------------------------------------------ inside

  static byte[] encode(BufferedImage bi, String meta, float q) {
    try {
      ByteArrayOutputStream out = new ByteArrayOutputStream();
      if (q < 0) {
        ImageIO.write(bi, "png", out);
      } else {
        javax.imageio.ImageWriter w = ImageIO.getImageWritersByFormatName("jpeg").next();
        javax.imageio.ImageWriteParam p = w.getDefaultWriteParam();
        p.setCompressionMode(javax.imageio.ImageWriteParam.MODE_EXPLICIT);
        p.setCompressionQuality(Math.max(0.05f, Math.min(1f, q)));
        javax.imageio.stream.ImageOutputStream ios = ImageIO.createImageOutputStream(out);
        w.setOutput(ios);
        w.write(null, new javax.imageio.IIOImage(bi, null, null), p);
        ios.close();
        w.dispose();
      }
      out.write(("GLIMB-TETHER\n" + meta).getBytes("UTF-8"));   // after the picture's end: viewers ignore it
      return out.toByteArray();
    } catch (IOException e) {
      return null;
    }
  }

  private void sendLoop() {
    while (true) {
      byte[] frame;
      synchronized (lock) {
        while (pending == null) {
          try { lock.wait(); } catch (InterruptedException e) { return; }
        }
        frame = pending;
        pending = null;
      }
      if (frame == null) continue;
      Socket[] all;
      synchronized (phones) { all = phones.toArray(new Socket[0]); }
      for (Socket s : all) {
        try {
          DataOutputStream o = new DataOutputStream(new BufferedOutputStream(s.getOutputStream(), 65536));
          o.writeInt(0x47544631);                            // "GTF1": a frame
          o.writeInt(frame.length);
          o.write(frame);
          o.flush();
          sent++;
        } catch (IOException e) {
          drop(s);
        }
      }
    }
  }

  private void listen(Socket s) {
    try {
      BufferedReader r = new BufferedReader(new InputStreamReader(s.getInputStream(), "UTF-8"));
      String line;
      while ((line = r.readLine()) != null) {
        synchronized (events) {
          if (events.size() < 256) events.add(line.trim());
        }
      }
    } catch (IOException ignored) {
    }
    drop(s);
  }

  private void drop(Socket s) {
    if (phones.remove(s)) {
      try { s.close(); } catch (IOException ignored) { }
      status = phones.isEmpty() ? "waiting for a phone on port " + port : phones.size() + " phone(s) connected";
      System.out.println("TETHER: a phone left");
    }
  }
}
