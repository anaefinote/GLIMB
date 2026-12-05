// GlimbTether - ANA DROP TETHER, the phone side (APDE). The PC renders; the phone presents.
// It connects to a Processing sketch on the PC that uses TetherSend, shows its frames full screen
// and sends your touches back - every finger, as its own mouse (multitouch). Java 6 syntax on purpose (APDE).
//
// USB cable:          leave HOST = "localhost" and click TETHER in ANA DROP (it runs adb reverse).
// Wi-Fi / LAN:        set HOST to the PC's address that ANA DROP's TETHER shows (e.g. "192.168.1.20").
// Tailscale:          set HOST to the PC's Tailscale address (100.x.x.x).
import java.net.Socket;
import java.io.DataInputStream;
import java.io.OutputStream;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;

String HOST = "localhost";
int PORT = 7777;

PImage frame;
String note = "", state = "connecting...";
volatile boolean fresh = false;
volatile Bitmap incoming, spare;
final Object swap = new Object();
volatile double decodeMs = 0;
volatile String pcMs = "";
int[] px;
volatile String incomingNote = "";
int frames = 0, lastCount = 0, lastMs = 0;
float fps = 0;
long bytes = 0;
OutputStream toPc;
boolean SHOW_FINGERS = false;          // true: rings under your fingers at once (touches work either way)
float imgX, imgY, imgW = 1, imgH = 1;   // where the picture is on this screen (touches are sent relative to it)

void setup() {
  fullScreen();                     // follows how the phone or tablet is held: landscape suits Previz, portrait suits Yorda
  textSize(26);
  Thread t = new Thread(new Runnable() {
    public void run() { connectLoop(); }
  });
  t.setDaemon(true);
  Thread so = new Thread(new Runnable() {
    public void run() { sendLoop(); }
  });
  so.setDaemon(true);
  so.start();
  t.start();
}

void connectLoop() {
  while (true) {
    try {
      state = "connecting to " + HOST + ":" + PORT + "...";
      Socket s = new Socket(HOST, PORT);
      s.setTcpNoDelay(true);
      toPc = s.getOutputStream();
      state = "connected to " + HOST;
      say("size " + width + " " + height);         // the PC shrinks frames to this screen
      DataInputStream in = new DataInputStream(new java.io.BufferedInputStream(s.getInputStream(), 65536));
      while (true) {
        int magic = in.readInt();
        int len = in.readInt();
        if (magic != 0x47544631 || len <= 0 || len > 64 * 1024 * 1024) throw new java.io.IOException("not a TETHER stream");
        byte[] data = new byte[len];
        in.readFully(data);
        bytes += len;
        long t0 = System.nanoTime();
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inMutable = true;
        Bitmap reuse = spare;
        if (reuse != null) o.inBitmap = reuse;              // reuse the last picture's memory: no clean-up stalls
        Bitmap b;
        try {
          b = BitmapFactory.decodeByteArray(data, 0, len, o);
        } catch (IllegalArgumentException sizeChanged) {
          o.inBitmap = null;
          b = BitmapFactory.decodeByteArray(data, 0, len, o);
        }
        decodeMs = (System.nanoTime() - t0) / 1000000.0;
        String n = notes(data, "note=");
        String enc = notes(data, "enc=");
        if (b != null) {
          synchronized (swap) {
            spare = incoming;                               // the one draw() has finished with becomes the next spare
            incoming = b;
            incomingNote = n;
            pcMs = enc;
            fresh = true;
          }
        }
      }
    } catch (Exception e) {
      toPc = null;
      state = "not connected (" + e.getClass().getSimpleName() + ") - retrying";
      try { Thread.sleep(2000); } catch (InterruptedException ie) { }
    }
  }
}

// the notes after the picture (pngmesh-style, after PNG's IEND or JPEG's end): "GLIMB-TETHER\n...note=..."
String notes(byte[] d, String key) {
  String tail = "";
  byte[] mark = { 'G', 'L', 'I', 'M', 'B', '-', 'T', 'E', 'T', 'H', 'E', 'R' };
  for (int i = d.length - mark.length; i >= 0 && i > d.length - 4096; i--) {
    boolean m = true;
    for (int k = 0; k < mark.length && m; k++) m = d[i + k] == mark[k];
    if (m) {
      try { tail = new String(d, i, d.length - i, "UTF-8"); } catch (Exception e) { }
      break;
    }
  }
  int k = tail.indexOf("\n" + key);
  if (k < 0) return "";
  k += 1 + key.length();
  int e = tail.indexOf('\n', k);
  return e < 0 ? tail.substring(k) : tail.substring(k, e);
}

void draw() {
  background(0);
  if (fresh) {
    synchronized (swap) {
      Bitmap b = incoming;
      fresh = false;
      int w = b.getWidth(), h = b.getHeight();
      if (frame == null || frame.width != w || frame.height != h) {
        frame = createImage(w, h, RGB);
        px = new int[w * h];
      }
      b.getPixels(px, 0, w, 0, 0, w, h);
      note = incomingNote;
    }
    frame.loadPixels();
    System.arraycopy(px, 0, frame.pixels, 0, px.length);
    frame.updatePixels();
    frames++;
  }
  if (frame != null) {
    float s = min((float) width / frame.width, (float) height / frame.height);
    float w = frame.width * s, h = frame.height * s;
    imgX = (width - w) / 2; imgY = (height - h) / 2; imgW = w; imgH = h;
    image(frame, imgX, imgY, w, h);
  }
  // instant touch echo: your fingers are drawn here at once, before the PC's frame (with its cursors) arrives
  if (SHOW_FINGERS) {
    noFill();
    stroke(255);
    strokeWeight(4);
    synchronized (held) {
      for (float[] f : held.values()) ellipse(f[0], f[1], 70, 70);
    }
    noStroke();
  }
  if (millis() - lastMs > 1000) {
    fps = (frames - lastCount) * 1000.0 / max(1, millis() - lastMs);
    lastCount = frames;
    lastMs = millis();
  }
  fill(0, 160);
  noStroke();
  rect(0, height - 90, width, 90);
  fill(255);
  text("TETHER  " + state, 20, height - 55);
  text(nf(fps, 0, 1) + " frames/s  |  PC squeeze " + pcMs + " ms  |  phone unpack " + nf((float) decodeMs, 0, 0) + " ms  |  " + (frame == null ? "" : frame.width + "x" + frame.height) + "  |  " + note, 20, height - 20);
}

// touches are written to the PC from their own thread (Android forbids network on the touch thread)
java.util.concurrent.LinkedBlockingQueue<String> outbox = new java.util.concurrent.LinkedBlockingQueue<String>();

void say(String line) {
  if (toPc != null && outbox.size() < 1000) outbox.offer(line);
}

void sendLoop() {
  while (true) {
    try {
      String line = outbox.take();
      OutputStream o = toPc;
      if (o == null) continue;
      StringBuilder b = new StringBuilder(line).append('\n');
      String more;
      while ((more = outbox.poll()) != null) b.append(more).append('\n');   // send everything waiting in one go
      o.write(b.toString().getBytes("UTF-8"));
      o.flush();
    } catch (Exception e) {
    }
  }
}

// MULTITOUCH: every finger goes to the PC as its own mouse: "down F x y", "move F x y", "up F x y"
// (F = the finger's id, x and y 0..1 across the picture). The PC draws each finger as a cursor in this phone's colour.
// Read straight from Android's touch events, so fingers that lift while others stay down are told apart exactly.
java.util.HashMap<Integer, float[]> held = new java.util.HashMap<Integer, float[]>();

String at(float x, float y) {
  return nf(constrain((x - imgX) / imgW, 0, 1), 0, 4) + " " + nf(constrain((y - imgY) / imgH, 0, 1), 0, 4);
}

public boolean surfaceTouchEvent(android.view.MotionEvent e) {
  synchronized (held) { fingerEvent(e); }
  return super.surfaceTouchEvent(e);
}

void fingerEvent(android.view.MotionEvent e) {
  int a = e.getActionMasked();
  if (a == android.view.MotionEvent.ACTION_DOWN || a == android.view.MotionEvent.ACTION_POINTER_DOWN) {
    int i = e.getActionIndex();
    int id = e.getPointerId(i);
    held.put(id, new float[] { e.getX(i), e.getY(i) });
    say("down " + id + " " + at(e.getX(i), e.getY(i)));
  } else if (a == android.view.MotionEvent.ACTION_MOVE) {
    for (int i = 0; i < e.getPointerCount(); i++) {
      int id = e.getPointerId(i);
      float[] last = held.get(id);
      if (last != null && (last[0] != e.getX(i) || last[1] != e.getY(i))) {
        last[0] = e.getX(i);
        last[1] = e.getY(i);
        say("move " + id + " " + at(last[0], last[1]));
      }
    }
  } else if (a == android.view.MotionEvent.ACTION_UP || a == android.view.MotionEvent.ACTION_POINTER_UP) {
    int i = e.getActionIndex();
    int id = e.getPointerId(i);
    held.remove(id);
    say("up " + id + " " + at(e.getX(i), e.getY(i)));
  } else if (a == android.view.MotionEvent.ACTION_CANCEL) {
    for (Integer id : held.keySet()) {
      float[] last = held.get(id);
      say("up " + id + " " + at(last[0], last[1]));
    }
    held.clear();
  }
}
