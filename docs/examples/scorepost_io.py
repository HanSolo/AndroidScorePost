#!/usr/bin/env python3
"""Reads and writes .scorepost packages (format 1). Reference for the Android implementation.

Container:  "SPK1" | 8 bytes big-endian length N of the manifest | manifest JSON (N bytes) | blob 0 | blob 1 ...
The manifest field `blobSizes` gives the size of every blob in order. Images and fonts are referenced by blob index.
"""
import base64, json, struct, sys

MAGIC = b"SPK1"


def read_package(path):
    data = open(path, "rb").read()
    if len(data) < 12 or data[:4] != MAGIC:
        raise ValueError("not a ScorePost package")
    (length,) = struct.unpack(">Q", data[4:12])
    manifest = json.loads(data[12:12 + length].decode("utf-8"))
    if manifest.get("format", 1) > 1:
        raise ValueError("newer format")
    blobs, offset = [], 12 + length
    for size in manifest["blobSizes"]:
        blobs.append(data[offset:offset + size])
        offset += size
    return manifest, blobs


def settings_json(league):
    """`settings` values are base64 strings (Swift encodes Data that way); decoded they are JSON."""
    return {key: json.loads(base64.b64decode(value)) for key, value in league.get("settings", {}).items()}


def write_package(path, manifest, blobs):
    manifest = dict(manifest)
    manifest["format"] = 1
    manifest["blobSizes"] = [len(b) for b in blobs]
    body = json.dumps(manifest, separators=(",", ":")).encode("utf-8")
    with open(path, "wb") as f:
        f.write(MAGIC + struct.pack(">Q", len(body)) + body)
        for blob in blobs:
            f.write(blob)


if __name__ == "__main__":
    manifest, blobs = read_package(sys.argv[1])
    print("format", manifest["format"], "created", manifest["created"], "blobs", len(blobs))
    for league in manifest["leagues"]:
        print("league:", league["name"], "teams:", [t["name"] for t in league["teams"]])
        for key, value in settings_json(league).items():
            print("  ", key, "->", json.dumps(value)[:110])
    print("overlays:", [o["name"] for o in manifest["overlays"]], "sponsors:", [s["name"] for s in manifest["sponsors"]],
          "icons:", [i["name"] for i in manifest.get("icons") or []], "fonts:", [f["fileName"] for f in manifest["fonts"]])
