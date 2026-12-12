# -*- coding: utf-8 -*-
"""sanr-info 一键构建：javac 直编 -> 打 jar -> 产物校验。"""
import json
import shutil
import subprocess
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parent
MC_BASE = Path("F:/桌面/桌面/.minecraft/versions/26.2-Fabric 0.19.5")
MC_JAR = MC_BASE / "26.2-Fabric 0.19.5.jar"
LIBS = Path("F:/桌面/桌面/.minecraft/libraries")
MODS = MC_BASE / "mods"
FAPI_JAR = next(MODS.glob("fabric-api-*.jar"))
CARPET_JAR = next(p for p in MODS.glob("*.jar") if p.name.startswith("[地毯] fabric-carpet-"))
DEPS = ROOT / ".deps"

SRC = ROOT / "src" / "main" / "java"
RES = ROOT / "src" / "main" / "resources"
CLASSES = ROOT / "build" / "classes"
MOD_VERSION = json.loads((RES / "fabric.mod.json").read_text(encoding="utf-8"))["version"]
JAR_OUT = ROOT / "build" / "libs" / f"sanr-info-{MOD_VERSION}.jar"


def prepare():
    DEPS.mkdir(parents=True, exist_ok=True)
    if not any(DEPS.glob("*.jar")):
        with zipfile.ZipFile(FAPI_JAR) as z:
            for name in z.namelist():
                if name.startswith("META-INF/jars/") and name.endswith(".jar"):
                    (DEPS / Path(name).name).write_bytes(z.read(name))
    return [MC_JAR, CARPET_JAR, FAPI_JAR] + sorted(DEPS.glob("*.jar")) + sorted(LIBS.rglob("*.jar"))


def main():
    classpath = prepare()
    shutil.rmtree(CLASSES, ignore_errors=True)
    CLASSES.mkdir(parents=True, exist_ok=True)
    sources = sorted(SRC.rglob("*.java"))
    argfile = ROOT / "build" / "javac.args"
    argfile.parent.mkdir(parents=True, exist_ok=True)

    cp = ";".join(str(p).replace("\\", "/") for p in classpath)
    cp_arg = '"' + cp + '"'
    argfile.write_text(
        "--release 25\n-encoding UTF-8\n-nowarn\n-cp\n" + cp_arg + "\n-d\n" + str(CLASSES) + "\n"
        + "\n".join(str(p) for p in sources), encoding="utf-8")

    print("classpath jars:", len(classpath), "| sources:", len(sources))
    r = subprocess.run(["javac", "@" + str(argfile)], capture_output=True)
    if r.returncode:
        print(r.stdout.decode("gbk", "replace")[-4000:])
        print(r.stderr.decode("gbk", "replace")[-2000:])
        raise SystemExit("javac failed")

    JAR_OUT.parent.mkdir(parents=True, exist_ok=True)
    with zipfile.ZipFile(JAR_OUT, "w", zipfile.ZIP_DEFLATED) as z:
        import os
        for root, _, files in os.walk(CLASSES):
            for f in files:
                p = Path(root) / f
                z.write(p, p.relative_to(CLASSES).as_posix())
        for p in sorted(RES.rglob("*")):
            if p.is_file():
                z.write(p, p.relative_to(RES).as_posix())

    with zipfile.ZipFile(JAR_OUT) as z:
        assert z.testzip() is None, "zip bad"
        fm = json.loads(z.read("fabric.mod.json").decode("utf-8"))
        assert fm["id"] == "sanr-info", fm["id"]
        assert "com/ansanr/info/SanrInfo.class" in z.namelist()
        print("zip OK | id:", fm["id"], "| version:", fm["version"])
        print("jar:", JAR_OUT, JAR_OUT.stat().st_size, "bytes")


if __name__ == "__main__":
    main()
