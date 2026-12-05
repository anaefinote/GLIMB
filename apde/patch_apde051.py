"""Turn a checkout of Calsign/APDE v0.5.1-alpha into APDE GLIMB 0.5.1 (run from the checkout's root).

0.5.1 targets Android 8.1 (SDK 27), which is why it runs its build tools (aapt) on newer phones.
Changes: own app ids (installs next to APDE), GLIMB pre-installed by GlimbBootstrap, and the
repositories it can still reach today.
"""
import io, os, re, sys, zipfile

glimb_dir = sys.argv[1]

def edit(path, fn):
    with io.open(path, encoding='utf-8') as f:
        s = f.read()
    t = fn(s)
    if t == s:
        raise SystemExit('patch_apde051: nothing changed in ' + path)
    with io.open(path, 'w', encoding='utf-8') as f:
        f.write(t)
    print('patched', path)

# repositories: Maven Central first, JCenter (read-only today) last
# JCenter is gone; Aliyun's mirror kept its artifacts (e.g. com.takisoft.fix:preference-v7, JCenter-only)
edit('build.gradle', lambda s: s.replace('jcenter()\n        google()',
     "google()\n        mavenCentral()\n        maven { url 'https://maven.aliyun.com/repository/jcenter' }\n        maven { url 'https://maven.aliyun.com/repository/public' }\n        jcenter()"))

for root, dirs, files in os.walk('.'):
    parts = os.path.relpath(root, '.').split(os.sep)
    if '.git' in parts or (len(parts) >= 2 and parts[1] == 'build'):
        continue
    for name in files:
        if not name.endswith(('.java', '.xml', '.gradle')):
            continue
        p = os.path.join(root, name)
        if p.replace(os.sep, '/').endswith('sketch-preview/src/main/AndroidManifest.xml'):
            continue
        with io.open(p, encoding='utf-8', errors='replace') as f:
            s = f.read()
        t = (s.replace('"com.calsignlabs.apde.sketchpreview"', '"com.glimb.apde.sketchpreview"')
              .replace('"package:com.calsignlabs.apde.sketchpreview"', '"package:com.glimb.apde.sketchpreview"')
              .replace('com.calsignlabs.apde.fileprovider', 'com.glimb.apde.fileprovider')
              .replace('setPackage("com.calsignlabs.apde")', 'setPackage("com.glimb.apde")'))
        if t != s:
            with io.open(p, 'w', encoding='utf-8') as f:
                f.write(t)
            print('patched', p)

edit(os.path.join('APDE', 'build.gradle'), lambda s: s.replace('applicationId "com.calsignlabs.apde"', 'applicationId "com.glimb.apde"')
     .replace('versionName "0.5.1"', 'versionName "0.5.1-glimb"'))
edit(os.path.join('APDE', 'src', 'main', 'res', 'values', 'strings.xml'),
     lambda s: s.replace('<string name="apde_app_title">APDE</string>', '<string name="apde_app_title">APDE GLIMB</string>'))

# the previewer APDE assembles on the phone: rename its package inside preview_build.zip
pz = os.path.join('APDE', 'src', 'main', 'assets', 'preview_build.zip')
tmp = pz + '.new'
with zipfile.ZipFile(pz) as zin, zipfile.ZipFile(tmp, 'w', zipfile.ZIP_DEFLATED) as zout:
    for item in zin.infolist():
        data = zin.read(item.filename)
        if item.filename == 'AndroidManifest.xml':
            text = data.decode('utf-8')
            if 'com.calsignlabs.apde.sketchpreview' not in text:
                raise SystemExit('patch_apde051: previewer manifest has no package to rename')
            data = text.replace('package="com.calsignlabs.apde.sketchpreview"', 'package="com.glimb.apde.sketchpreview"').encode('utf-8')
            print('patched preview_build.zip AndroidManifest.xml')
        zout.writestr(item, data)
os.replace(tmp, pz)

# GLIMB bootstrap before APDE lists its libraries
src = os.path.join('APDE', 'src', 'main', 'java', 'com', 'calsignlabs', 'apde')
with io.open(os.path.join(glimb_dir, 'apde', 'GlimbBootstrap.java'), encoding='utf-8') as f:
    boot = f.read()
with io.open(os.path.join(src, 'GlimbBootstrap.java'), 'w', encoding='utf-8') as f:
    f.write(boot)
edit(os.path.join(src, 'APDE.java'), lambda s: s.replace(
    'public void rebuildLibraryList() {', 'public void rebuildLibraryList() {\n\t\tGlimbBootstrap.install(this);', 1))
print('APDE GLIMB 0.5.1 patch applied')
