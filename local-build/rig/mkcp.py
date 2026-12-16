import json, os, sys
prism = os.path.join(os.environ["APPDATA"], "PrismLauncher")
mods = os.path.join(prism, "instances", "All the Mods 10- To the Sky   ATM10SKY", "minecraft", "mods")
lib = os.path.join(prism, "libraries")
first = [
    os.path.join(lib, "net", "neoforged", "neoforge", "21.1.265", "neoforge-21.1.265-client.jar"),
    os.path.join(lib, "net", "minecraft", "client", "1.21.1-20240808.144430", "client-1.21.1-20240808.144430-srg.jar"),
    os.path.join(lib, "net", "neoforged", "neoforge", "21.1.265", "neoforge-21.1.265-universal.jar"),
]
# The official Cyclops Core jar is taken from local-build/original, as the one in mods is the patched one
official = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "original", "cyclopscore-1.21.1-neoforge-1.30.2.jar")
modjars = [os.path.normpath(official)]
rest, absent = [], []
for meta in (("net.minecraft", "1.21.1.json"), ("net.neoforged", "21.1.265.json")):
    d = json.load(open(os.path.join(prism, "meta", *meta), encoding="utf-8"))
    for key in ("libraries", "mavenFiles"):
        for l in d.get(key, []):
            parts = l["name"].split(":")
            if len(parts) > 3 and "natives" in parts[3]:
                continue
            g, a, v = parts[0], parts[1], parts[2]
            name = a + "-" + v + ("-" + parts[3] if len(parts) > 3 else "") + ".jar"
            p = os.path.join(lib, *g.split("."), a, v, name)
            if "installer" in name:
                continue
            (rest if os.path.exists(p) else absent).append(p)
cp = first + modjars + [p for p in dict.fromkeys(rest) if p not in first]
missing = [p for p in first + modjars if not os.path.exists(p)]
print("missing required:", missing); print("listed but not on disk:", len(absent)); print("jars on classpath:", len(cp))
print("guava:", [os.path.basename(p) for p in cp if "guava" in p])
with open(sys.argv[1], "w", encoding="utf-8") as fh:
    fh.write('-cp "' + ";".join(p.replace("\\", "/") for p in cp) + '"\n')
