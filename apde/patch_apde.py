"""Turn a checkout of Calsign/APDE into APDE GLIMB (run from the APDE checkout's root).

- new app ids (com.glimb.apde, com.glimb.apde.sketchpreview, own file provider) so it installs
  next to the original APDE;
- targets Android 8.1 (SDK 28): newer targets stop APDE running its build tools (AAPT) on the
  phone, which is why APDE 0.5.3 fails on newer phones while 0.5.1 (SDK 27) works;
- GLIMB pre-installed: GlimbBootstrap copies the library and example sketches from the app's
  assets into the sketchbook before APDE lists its libraries.
"""
import io, os, re, sys

glimb_dir = sys.argv[1]           # the GLIMB checkout (for GlimbBootstrap.java)

def edit(path, fn):
    with io.open(path, encoding='utf-8') as f:
        s = f.read()
    t = fn(s)
    if t == s:
        raise SystemExit('patch_apde: nothing changed in ' + path)
    with io.open(path, 'w', encoding='utf-8') as f:
        f.write(t)

# 1. quoted package names, everywhere in sources, manifests and build scripts
skip = {os.path.join('sketch-preview', 'src', 'main', 'AndroidManifest.xml')}
for root, dirs, files in os.walk('.'):
    parts = os.path.relpath(root, '.').split(os.sep)
    if '.git' in parts or (len(parts) >= 2 and parts[1] == 'build') or parts[0] == 'build':
        continue                  # git data and gradle's output folders, not APDE's own build/ package
    for name in files:
        if not name.endswith(('.java', '.xml', '.gradle')):
            continue
        p = os.path.join(root, name)
        rel = os.path.relpath(p, '.')
        with io.open(p, encoding='utf-8', errors='replace') as f:
            s = f.read()
        t = s.replace('"com.calsignlabs.apde.sketchpreview"', '"com.glimb.apde.sketchpreview"')
        t = t.replace('com.calsignlabs.apde.fileprovider', 'com.glimb.apde.fileprovider')
        t = t.replace('"package:com.calsignlabs.apde.sketchpreview"', '"package:com.glimb.apde.sketchpreview"')
        t = t.replace('setPackage("com.calsignlabs.apde")', 'setPackage("com.glimb.apde")')
        if rel in skip:
            t = s.replace('setPackage("com.calsignlabs.apde")', 'setPackage("com.glimb.apde")')
        if t != s:
            with io.open(p, 'w', encoding='utf-8') as f:
                f.write(t)
            print('patched', rel)

# the log broadcaster that APDE injects into sketches (an asset, not built by gradle)
lb = os.path.join('APDE', 'src', 'main', 'assets', 'log-broadcaster', 'APDEInternalLogBroadcasterUtil.java')
if os.path.exists(lb):
    with io.open(lb, encoding='utf-8') as f:
        if 'setPackage("com.calsignlabs.apde")' in f.read():
            edit(lb, lambda s: s.replace('setPackage("com.calsignlabs.apde")', 'setPackage("com.glimb.apde")'))

# 2. app ids, target SDK, name
edit(os.path.join('APDE', 'build.gradle'), lambda s: re.sub(r'targetSdkVersion \d+', 'targetSdkVersion 28',
     s.replace('applicationId "com.calsignlabs.apde"', 'applicationId "com.glimb.apde"')
      .replace('versionName "0.5.3"', 'versionName "0.5.3-glimb"')))
edit(os.path.join('sketch-preview', 'build.gradle'), lambda s: re.sub(r'targetSdkVersion \d+', 'targetSdkVersion 28', s))
# the previewer APDE builds on the phone: its manifest's package and target
edit(os.path.join('gradle', 'previewBuild.gradle'), lambda s: s.replace('targetSdk = 35', 'targetSdk = 28')
     .replace("task previewBuildManifest(type: EditManifestTask) {",
              "task previewBuildManifest(type: EditManifestTask) {\n    doLast {\n        def f = new File(project.previewBuild, 'AndroidManifest.xml')\n"
              "        f.text = f.text.replace('package=\"com.calsignlabs.apde.sketchpreview\"', 'package=\"com.glimb.apde.sketchpreview\"')\n    }"))
edit(os.path.join('APDE', 'src', 'main', 'res', 'values', 'strings.xml'),
     lambda s: s.replace('<string name="apde_app_title">APDE</string>', '<string name="apde_app_title">APDE GLIMB</string>'))

# 3. GLIMB bootstrap, called before APDE lists its libraries
src = os.path.join('APDE', 'src', 'main', 'java', 'com', 'calsignlabs', 'apde')
with io.open(os.path.join(glimb_dir, 'apde', 'GlimbBootstrap.java'), encoding='utf-8') as f:
    boot = f.read()
with io.open(os.path.join(src, 'GlimbBootstrap.java'), 'w', encoding='utf-8') as f:
    f.write(boot)
edit(os.path.join(src, 'APDE.java'), lambda s: s.replace(
    'public void rebuildLibraryList() {\n\t\timportToLibraryTable.clear();',
    'public void rebuildLibraryList() {\n\t\tGlimbBootstrap.install(this);\n\t\timportToLibraryTable.clear();'))
print('APDE GLIMB patch applied')
