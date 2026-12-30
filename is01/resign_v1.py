"""jarsigner 済みAPKの署名ブロックを、Android 1.6 が検証できる「署名属性なし」のPKCS#7に差し替える。
usage: resign_v1.py in.apk out.apk key.pem cert.pem"""
import subprocess, sys, zipfile
src, dst, key, cert = sys.argv[1:]
with zipfile.ZipFile(src) as zi, zipfile.ZipFile(dst, "w", zipfile.ZIP_DEFLATED) as zo:
    sf = next(n for n in zi.namelist() if n.startswith("META-INF/") and n.endswith(".SF"))
    p7 = subprocess.run(["openssl", "smime", "-sign", "-binary", "-noattr", "-md", "sha1", "-outform", "DER",
                         "-signer", cert, "-inkey", key], input=zi.read(sf), stdout=subprocess.PIPE, check=True).stdout
    for i in zi.infolist():
        zo.writestr(i, p7 if i.filename == sf[:-3] + ".RSA" else zi.read(i.filename), i.compress_type)  # 無圧縮の素材はそのまま
