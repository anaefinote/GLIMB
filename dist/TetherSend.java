// TetherSend - ANA DROP TETHER, the sketch side (Processing 1.5.1, plain Java 6). Also works in sketches GLIMB runs.
//
// Add this file to any sketch folder as a tab. The sketch keeps doing what it does. Three lines:
//
//   TetherSend tether;                                   // with the other globals
//   tether = new TetherSend(7777);                       // in setup()
//   tether.drive(this);                                  // first line of draw(): phones work the sketch's own mouse
//   loadPixels(); tether.send(pixels, width, height, "a note");     // last lines of draw(): the window to the phones
//
// MULTIMOUSE / MULTITOUCH
//   Any number of phones can connect, and every finger on every phone is its own cursor. drive(this) plays each
//   cursor's touches through the sketch's own mousePressed / mouseDragged / mouseReleased / mouseClicked, switching
//   mouseX, mouseY, pmouseX, pmouseY and mousePressed to that cursor for the call and back again afterwards, so the
//   PC's mouse and every finger work the sketch at the same time without fighting. While the PC mouse is idle and a
//   finger is down, the sketch's mouseX / mouseY / mousePressed follow that finger, so sketches that read the mouse
//   inside draw() work from the phone too.
//   With tether.showCursors = true; every cursor is drawn on the frames the phones see (one colour per phone, a filled dot while pressed), and the
//   PC's mouse as a white ring, so everyone sees everyone.
//   For sketches written for it: tether.cursors() is the virtual mouse array (id, phone, finger, x, y, down, colour).
//
// The phone connects over a USB cable (ANA DROP's TETHER sets up adb reverse), Wi-Fi, LAN or Tailscale.
// Each frame goes as PNG or JPEG with its notes after the picture (pngmesh-style), newest frame only:
// a slow phone never slows the sketch down. send() only copies the pixels (1-5 ms); squeezing happens on its own
// thread, shrunk to the biggest phone screen connected. tether.jpeg(0.85f) for live frames; PNG (default) is exact.
// Older sketches can still read touches one by one: tether.nextEvent() -> "down x y" / "move x y" / "up x y".
import java.awt.image.BufferedImage;
import java.io.*;
import java.lang.reflect.*;
import java.net.*;
import java.util.*;
import javax.imageio.ImageIO;

public class TetherSend {

  /** One virtual mouse: a finger on a phone. x, y are 0..1 across the picture. */
  public static class Cursor {
    public int id, phone, finger, color;
    public float x, y;
    public boolean down;
    public long lastMs;
    int sx = -1, sy = -1, downX, downY;               // where drive() last put it on the sketch, and where it went down
    boolean dragged;
    Cursor copy() {
      Cursor c = new Cursor();
      c.id = id; c.phone = phone; c.finger = finger; c.color = color; c.x = x; c.y = y; c.down = down; c.lastMs = lastMs;
      return c;
    }
  }

  /** One touch as it arrived: type is "down", "move" or "up". */
  public static class Touch {
    public String type;
    public int cursor, phone, finger;
    public float x, y;
    public boolean lost;                                  // an "up" made because the phone disconnected
  }

  static final int[] PHONE_COLORS = { 0xFF00E5FF, 0xFFFF4FD8, 0xFFFFD400, 0xFF5CFF5C, 0xFFFF7A1A, 0xFF9C7BFF };

  public final int port;
  private ServerSocket server;
  private final List<Socket> phones = Collections.synchronizedList(new ArrayList<Socket>());
  private final Map<Socket, Integer> phoneNo = Collections.synchronizedMap(new HashMap<Socket, Integer>());
  private int nextPhone = 1;
  private final Map<Socket, int[]> screens = Collections.synchronizedMap(new HashMap<Socket, int[]>());
  /** Shrink frames to fit the biggest phone screen connected (on by default). */
  public boolean fitToPhone = true;

  private void refit() {
    int w = 0, h = 0;
    synchronized (screens) {
      for (int[] d : screens.values()) { w = Math.max(w, Math.max(d[0], d[1])); h = Math.max(h, Math.min(d[0], d[1])); }
    }
    fitW = fitToPhone ? w : 0; fitH = fitToPhone ? h : 0;       // longer side to width: the picture is turned to fit either way
  }
  private final LinkedList<Touch> events = new LinkedList<Touch>();
  private final Map<Integer, Cursor> cursors = new LinkedHashMap<Integer, Cursor>();
  private int[] pendingPx;                                // the newest frame waiting to go (older ones are dropped)
  private int pendingW, pendingH;
  private String pendingNote;
  /** Milliseconds the last frame took to squeeze (shown on the phone). */
  public volatile int encodeMs = 0;
  private volatile int fitW = 0, fitH = 0;                // the largest phone screen connected: frames are shrunk to fit it
  private final Object lock = new Object();
  public volatile int sent = 0, dropped = 0;
  public volatile String status = "starting";
  private volatile float jpegQuality = -1;                // < 0: PNG
  /** Draw the cursors onto the frames the phones see (off by default: tether.showCursors = true; to show them). */
  public boolean showCursors = false;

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
            final int no;
            synchronized (phoneNo) { no = nextPhone++; phoneNo.put(s, no); }
            phones.add(s);
            status = phones.size() + " phone(s) connected";
            System.out.println("TETHER: phone " + no + " connected from " + s.getInetAddress().getHostAddress());
            Thread in = new Thread(new Runnable() {
              public void run() { listen(s, no); }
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
    System.arraycopy(pixels, 0, px, 0, px.length);          // the only work done on the sketch's own thread
    synchronized (lock) {
      if (pendingPx != null) dropped++;
      pendingPx = px; pendingW = w; pendingH = h; pendingNote = note == null ? "" : note.replace('\n', ' ');
      lock.notifyAll();
    }
  }

  public int phones() {
    return phones.size();
  }

  /** The virtual mouse array: every finger on every phone right now (copies; safe to keep). */
  public Cursor[] cursors() {
    synchronized (cursors) {
      Cursor[] a = new Cursor[cursors.size()];
      int i = 0;
      for (Cursor c : cursors.values()) a[i++] = c.copy();
      return a;
    }
  }

  /** The next touch from any phone, or null. */
  public Touch nextTouch() {
    synchronized (events) {
      return events.isEmpty() ? null : events.removeFirst();
    }
  }

  /** The next touch as text ("down x y", "move x y", "up x y"; x, y = 0..1 across the picture), or null. */
  public String nextEvent() {
    Touch t = nextTouch();
    return t == null ? null : t.type + " " + t.x + " " + t.y;
  }

  // ------------------------------------------------------------------ multimouse: drive the sketch's own mouse

  private Object sk;
  private Field fX, fY, fPX, fPY, fP, fB, fW, fH;
  private Method mPressed, mDragged, mReleased, mClicked;
  private int realX, realY, realPX, realPY;
  private boolean realP, wrote;
  private int wX, wY;
  private boolean wP;
  private volatile int pcX = -1, pcY = -1, pcW = 0, pcH = 0;

  /**
   * Call as the first line of draw(): tether.drive(this). Every touch from every phone goes through the sketch's own
   * mouse handlers, each finger as its own mouse; the PC's mouse keeps working alongside.
   */
  public void drive(Object sketch) {
    if (sketch == null) return;
    if (sketch != sk) bind(sketch);
    if (fX == null) return;
    try {
      int curX = fX.getInt(sk), curY = fY.getInt(sk);
      boolean curP = fP != null && fP.getBoolean(sk);
      if (!(wrote && curX == wX && curY == wY && curP == wP)) {           // the PC mouse moved or clicked since
        realX = curX; realY = curY; realP = curP;
        realPX = fPX != null ? fPX.getInt(sk) : curX;
        realPY = fPY != null ? fPY.getInt(sk) : curY;
      }
      int w = fW != null ? fW.getInt(sk) : 1, h = fH != null ? fH.getInt(sk) : 1;
      pcX = realX; pcY = realY; pcW = w; pcH = h;

      Touch t;
      while ((t = nextTouch()) != null) {
        Cursor c;
        synchronized (cursors) { c = cursors.get(t.cursor); }
        if (c == null) { c = new Cursor(); c.id = t.cursor; }
        int nx = Math.round(t.x * (w - 1)), ny = Math.round(t.y * (h - 1));
        set(fPX, c.sx < 0 ? nx : c.sx);
        set(fPY, c.sy < 0 ? ny : c.sy);
        set(fX, nx);
        set(fY, ny);
        if (fB != null) fB.setInt(sk, 37);                                  // LEFT
        if (t.type.equals("down")) {
          setP(true);
          c.downX = nx; c.downY = ny; c.dragged = false;
          call(mPressed);
        } else if (t.type.equals("move")) {
          setP(true);
          if (Math.abs(nx - c.downX) + Math.abs(ny - c.downY) > 6) c.dragged = true;
          call(mDragged);
        } else if (t.type.equals("up")) {
          setP(false);
          call(mReleased);
          if (!c.dragged && !t.lost) call(mClicked);
        }
        c.sx = nx; c.sy = ny;
      }

      // between calls: the PC's own mouse, unless it is idle and a finger is holding the sketch
      Cursor hold = null;
      if (!realP) {
        synchronized (cursors) {
          for (Cursor c : cursors.values()) if (c.down && (hold == null || c.lastMs > hold.lastMs)) hold = c;
        }
      }
      if (hold != null && hold.sx >= 0) {
        set(fPX, hold.sx); set(fPY, hold.sy); set(fX, hold.sx); set(fY, hold.sy); setP(true);
        wrote = true; wX = hold.sx; wY = hold.sy; wP = true;
      } else {
        set(fPX, realPX); set(fPY, realPY); set(fX, realX); set(fY, realY); setP(realP);
        wrote = false;
      }
    } catch (IllegalAccessException e) {
      System.err.println("TETHER: can't drive the mouse: " + e);
      fX = null;
    }
  }

  private void bind(Object sketch) {
    sk = sketch;
    Class<?> c = sketch.getClass();
    fX = field(c, "mouseX"); fY = field(c, "mouseY"); fPX = field(c, "pmouseX"); fPY = field(c, "pmouseY");
    fP = field(c, "mousePressed"); fB = field(c, "mouseButton"); fW = field(c, "width"); fH = field(c, "height");
    mPressed = method(c, "mousePressed"); mDragged = method(c, "mouseDragged");
    mReleased = method(c, "mouseReleased"); mClicked = method(c, "mouseClicked");
    if (fX == null || fY == null) System.err.println("TETHER: this sketch has no mouseX / mouseY to drive");
  }

  private static Field field(Class<?> c, String n) {
    try { Field f = c.getField(n); f.setAccessible(true); return f; } catch (Exception e) { return null; }
  }

  private static Method method(Class<?> c, String n) {
    try { Method m = c.getMethod(n); m.setAccessible(true); return m; } catch (Exception e) { return null; }
  }

  private void set(Field f, int v) throws IllegalAccessException {
    if (f != null) f.setInt(sk, v);
  }

  private void setP(boolean v) throws IllegalAccessException {
    if (fP != null) fP.setBoolean(sk, v);
  }

  private void call(Method m) {
    if (m == null) return;
    try {
      m.invoke(sk);
    } catch (InvocationTargetException e) {
      System.err.println("TETHER: the sketch's " + m.getName() + "() failed on a phone touch:");
      e.getCause().printStackTrace();
    } catch (IllegalAccessException e) {
      System.err.println("TETHER: " + e);
    }
  }

  // ------------------------------------------------------------------ inside

  private void drawCursors(int[] px, int w, int h) {
    int r = Math.max(7, Math.min(w, h) / 45);
    long now = System.currentTimeMillis();
    Cursor[] all = cursors();
    for (Cursor c : all) {
      if (!c.down && now - c.lastMs > 1500) continue;                     // a lifted finger fades out after 1.5 s
      ring(px, w, h, Math.round(c.x * (w - 1)), Math.round(c.y * (h - 1)), r, c.color, c.down);
    }
    if (pcX >= 0 && pcW > 0 && pcH > 0)                                   // the PC's own mouse
      ring(px, w, h, pcX * w / pcW, pcY * h / pcH, Math.max(5, r * 2 / 3), 0xFFFFFFFF, false);
  }

  private static void ring(int[] px, int w, int h, int cx, int cy, int r, int col, boolean filled) {
    int R = r + 3;
    for (int y = Math.max(0, cy - R); y <= Math.min(h - 1, cy + R); y++) {
      for (int x = Math.max(0, cx - R); x <= Math.min(w - 1, cx + R); x++) {
        double d = Math.sqrt((x - cx) * (x - cx) + (y - cy) * (y - cy));
        if (Math.abs(d - r) < 1.6 || (filled && d < r * 0.45)) px[y * w + x] = col;
        else if (Math.abs(d - r) < 3.2 || (filled && d < r * 0.45 + 1.6)) px[y * w + x] = 0xFF000000;   // outline
      }
    }
  }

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
      int[] px; int w, h; String note;
      synchronized (lock) {
        while (pendingPx == null) {
          try { lock.wait(); } catch (InterruptedException e) { return; }
        }
        px = pendingPx; w = pendingW; h = pendingH; note = pendingNote;
        pendingPx = null;
      }
      long t0 = System.nanoTime();
      if (showCursors) drawCursors(px, w, h);
      BufferedImage bi = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
      bi.setRGB(0, 0, w, h, px, 0, w);
      int fw = fitW, fh = fitH;
      if (fw > 0 && fh > 0 && (w > fw || h > fh)) {             // shrink to the phone's screen: less to squeeze, send, unpack
        float s = Math.min((float) fw / w, (float) fh / h);
        int nw = Math.max(1, Math.round(w * s)), nh = Math.max(1, Math.round(h * s));
        BufferedImage small = new BufferedImage(nw, nh, BufferedImage.TYPE_INT_RGB);
        java.awt.Graphics2D g = small.createGraphics();
        g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.drawImage(bi, 0, 0, nw, nh, null);
        g.dispose();
        bi = small;
      }
      String meta = "w=" + bi.getWidth() + "\nh=" + bi.getHeight() + "\nsrc=" + w + "x" + h + "\nenc=" + encodeMs + "\nnote=" + note + "\n";
      byte[] frame = encode(bi, meta, jpegQuality);
      encodeMs = (int) ((System.nanoTime() - t0) / 1000000);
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

  // a phone's lines: "down F x y", "move F x y", "up F x y" (F = finger id), or the older "down x y" (finger 0)
  private void listen(Socket s, int no) {
    try {
      BufferedReader r = new BufferedReader(new InputStreamReader(s.getInputStream(), "UTF-8"));
      String line;
      while ((line = r.readLine()) != null) {
        String[] p = line.trim().split("\\s+");
        if (p.length == 3 && p[0].equals("size")) {           // the phone's screen, to shrink frames to
          try {
            int pw = Integer.parseInt(p[1]), ph = Integer.parseInt(p[2]);
            screens.put(s, new int[] { pw, ph });
            refit();
          } catch (NumberFormatException ignored) { }
          continue;
        }
        if (p.length < 3) continue;
        try {
          Touch t = new Touch();
          t.type = p[0];
          if (!(t.type.equals("down") || t.type.equals("move") || t.type.equals("up"))) continue;
          int k = p.length >= 4 ? 1 : 0;
          t.finger = k == 1 ? Integer.parseInt(p[1]) : 0;
          t.x = Math.max(0, Math.min(1, Float.parseFloat(p[1 + k])));
          t.y = Math.max(0, Math.min(1, Float.parseFloat(p[2 + k])));
          t.phone = no;
          t.cursor = no * 100 + (t.finger % 100);
          touch(t);
        } catch (NumberFormatException ignored) {
        }
      }
    } catch (IOException ignored) {
    }
    drop(s);
  }

  private void touch(Touch t) {
    synchronized (cursors) {
      Cursor c = cursors.get(t.cursor);
      if (c == null) {
        c = new Cursor();
        c.id = t.cursor; c.phone = t.phone; c.finger = t.finger;
        int base = PHONE_COLORS[(t.phone - 1) % PHONE_COLORS.length];
        c.color = t.finger == 0 ? base : blend(base, 0xFFFFFFFF, Math.min(0.6f, t.finger * 0.2f));
        cursors.put(t.cursor, c);
      }
      c.x = t.x; c.y = t.y; c.down = !t.type.equals("up"); c.lastMs = System.currentTimeMillis();
    }
    synchronized (events) {
      if (events.size() < 512) events.add(t);
    }
  }

  private static int blend(int a, int b, float f) {
    int r = (int) (((a >> 16) & 255) * (1 - f) + ((b >> 16) & 255) * f);
    int g = (int) (((a >> 8) & 255) * (1 - f) + ((b >> 8) & 255) * f);
    int bl = (int) ((a & 255) * (1 - f) + (b & 255) * f);
    return 0xFF000000 | (r << 16) | (g << 8) | bl;
  }

  private void drop(Socket s) {
    if (phones.remove(s)) {
      Integer no = phoneNo.remove(s);
      screens.remove(s);
      refit();
      try { s.close(); } catch (IOException ignored) { }
      if (no != null) {                                       // let go of anything that phone was holding
        List<Cursor> held = new ArrayList<Cursor>();
        synchronized (cursors) {
          Iterator<Cursor> it = cursors.values().iterator();
          while (it.hasNext()) {
            Cursor c = it.next();
            if (c.phone == no) {
              if (c.down) held.add(c.copy());
              it.remove();
            }
          }
        }
        synchronized (events) {
          for (Cursor c : held) {
            Touch t = new Touch();
            t.type = "up"; t.lost = true; t.cursor = c.id; t.phone = c.phone; t.finger = c.finger; t.x = c.x; t.y = c.y;
            events.add(t);
          }
        }
      }
      status = phones.isEmpty() ? "waiting for a phone on port " + port : phones.size() + " phone(s) connected";
      System.out.println("TETHER: phone " + no + " left");
    }
  }
}
