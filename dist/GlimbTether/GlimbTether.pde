// GlimbTether - ANA DROP TETHER, the phone side (APDE). The PC renders; the phone presents.
// It connects to a Processing sketch on the PC that uses TetherSend, shows its frames full screen
// and sends your touches back. Java 6 syntax on purpose (APDE).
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
volatile Bitmap incoming;
volatile String incomingNote = "";
int frames = 0, lastCount = 0, lastMs = 0;
float fps = 0;
long bytes = 0;
OutputStream toPc;
float imgX, imgY, imgW = 1, imgH = 1;   // where the picture is on this screen (touches are sent relative to it)

void setup() {
  fullScreen();                     // follows how the phone or tablet is held: landscape suits Previz, portrait suits Yorda
  textSize(26);
  Thread t = new Thread(new Runnable() {
    public void run() { connectLoop(); }
  });
  t.setDaemon(true);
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
      DataInputStream in = new DataInputStream(new java.io.BufferedInputStream(s.getInputStream(), 65536));
      while (true) {
        int magic = in.readInt();
        int len = in.readInt();
        if (magic != 0x47544631 || len <= 0 || len > 64 * 1024 * 1024) throw new java.io.IOException("not a TETHER stream");
        byte[] data = new byte[len];
        in.readFully(data);
        bytes += len;
        Bitmap b = BitmapFactory.decodeByteArray(data, 0, len);   // PNG or JPEG; the notes after it are ignored here
        String n = notes(data);
        if (b != null) {
          incoming = b;
          incomingNote = n;
          fresh = true;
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
String notes(byte[] d) {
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
  int k = tail.indexOf("note=");
  if (k < 0) return "";
  int e = tail.indexOf('\n', k);
  return e < 0 ? tail.substring(k + 5) : tail.substring(k + 5, e);
}

void draw() {
  background(0);
  if (fresh) {
    Bitmap b = incoming;
    fresh = false;
    int w = b.getWidth(), h = b.getHeight();
    if (frame == null || frame.width != w || frame.height != h) frame = createImage(w, h, RGB);
    frame.loadPixels();
    b.getPixels(frame.pixels, 0, w, 0, 0, w, h);
    frame.updatePixels();
    note = incomingNote;
    frames++;
  }
  if (frame != null) {
    float s = min((float) width / frame.width, (float) height / frame.height);
    float w = frame.width * s, h = frame.height * s;
    imgX = (width - w) / 2; imgY = (height - h) / 2; imgW = w; imgH = h;
    image(frame, imgX, imgY, w, h);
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
  text(nf(fps, 0, 1) + " frames/s  |  " + (bytes / 1024) + " KB  |  " + note, 20, height - 20);
}

void say(String line) {
  OutputStream o = toPc;
  if (o == null) return;
  try {
    o.write((line + "\n").getBytes("UTF-8"));
    o.flush();
  } catch (Exception e) {
  }
}

// touches go to the PC as mouse events on its window: down / move / up, x and y 0..1 across the picture
String at() {
  return nf(constrain((mouseX - imgX) / imgW, 0, 1), 0, 4) + " " + nf(constrain((mouseY - imgY) / imgH, 0, 1), 0, 4);
}

void mousePressed() {
  say("down " + at());
}

void mouseDragged() {
  say("move " + at());
}

void mouseReleased() {
  say("up " + at());
}
