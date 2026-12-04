package com.calsignlabs.apde;

import android.content.res.AssetManager;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

/**
 * APDE GLIMB: puts the GLIMB library (pre-dexed) and the GLIMB example sketches, shipped inside the
 * app's assets under glimb_bundle/, into the sketchbook. Runs before APDE lists its libraries, so
 * GLIMB is there on the first launch, wherever the sketchbook lives. A newer GLIMB in the app
 * replaces the library; sketches are only added when missing (your edits are kept).
 */
public final class GlimbBootstrap {

	private static final String BUNDLE = "glimb_bundle";

	private GlimbBootstrap() {
	}

	public static void install(APDE apde) {
		try {
			File libraries = apde.getLibrariesFolder();
			File sketchbook = apde.getSketchbookFolder();
			if (libraries == null || sketchbook == null) {
				return;
			}
			AssetManager assets = apde.getAssets();
			String version = read(assets, BUNDLE + "/VERSION");
			File stamp = new File(libraries, "glimb/.glimb_version");
			if (!version.equals(readFile(stamp))) {
				copyTree(assets, BUNDLE + "/libraries", libraries, true);
				write(stamp, version);
			}
			copyTree(assets, BUNDLE + "/sketchbook", sketchbook, false);
		} catch (IOException e) {
			System.err.println("APDE GLIMB: could not install GLIMB: " + e);
		}
	}

	private static void copyTree(AssetManager assets, String path, File dest, boolean overwrite) throws IOException {
		String[] children = assets.list(path);
		if (children == null || children.length == 0) {
			if (overwrite || !dest.exists()) {
				dest.getParentFile().mkdirs();
				InputStream in = assets.open(path);
				OutputStream out = new FileOutputStream(dest);
				try {
					byte[] buf = new byte[16384];
					int n;
					while ((n = in.read(buf)) > 0) {
						out.write(buf, 0, n);
					}
				} finally {
					in.close();
					out.close();
				}
			}
			return;
		}
		dest.mkdirs();
		for (String child : children) {
			copyTree(assets, path + "/" + child, new File(dest, child), overwrite);
		}
	}

	private static String read(AssetManager assets, String path) throws IOException {
		InputStream in = assets.open(path);
		try {
			StringBuilder sb = new StringBuilder();
			byte[] buf = new byte[256];
			int n;
			while ((n = in.read(buf)) > 0) {
				sb.append(new String(buf, 0, n, "UTF-8"));
			}
			return sb.toString().trim();
		} finally {
			in.close();
		}
	}

	private static String readFile(File f) {
		try {
			java.io.FileInputStream in = new java.io.FileInputStream(f);
			try {
				byte[] b = new byte[(int) f.length()];
				int got = in.read(b);
				return new String(b, 0, Math.max(got, 0), "UTF-8").trim();
			} finally {
				in.close();
			}
		} catch (IOException e) {
			return "";
		}
	}

	private static void write(File f, String s) throws IOException {
		f.getParentFile().mkdirs();
		FileOutputStream out = new FileOutputStream(f);
		try {
			out.write(s.getBytes("UTF-8"));
		} finally {
			out.close();
		}
	}
}
