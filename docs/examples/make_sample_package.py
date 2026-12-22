#!/usr/bin/env python3
"""Builds sample.scorepost in the exact JSON shapes the iOS app writes (Swift Codable conventions).
Hand-built from the Swift source, NOT exported by the app: if the iOS app rejects it, the spec is wrong."""
import base64, io, json, uuid
from PIL import Image, ImageDraw
from scorepost_io import write_package, read_package

def png(color, letter, size=256, wide=False):
    img = Image.new("RGBA", (size * (3 if wide else 1), size), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    if wide:
        d.rounded_rectangle((8, 40, img.width - 8, size - 40), 30, fill=color)
    else:
        d.ellipse((8, 8, size - 8, size - 8), fill=color)
    d.text((img.width / 2 - 8, size / 2 - 8), letter, fill="white")
    out = io.BytesIO(); img.save(out, "PNG"); return out.getvalue()

def U(): return str(uuid.uuid4()).upper()      # Swift writes UUIDs in upper case; read them case-insensitively

def b64(obj): return base64.b64encode(json.dumps(obj, separators=(",", ":")).encode()).decode()

league_id, home_id, away_id, sponsor_id = U(), U(), U(), U()
blobs = [png("#c8102e", "H"), png("#1e6bff", "A"), png("#444444", "S", wide=True), png("#ffb400", "L")]

looks = {
    "halftime": {
        "orientation": "horizontal", "mask": {"builtIn": {}}, "title": "HALFTIME", "dim": 0.8,
        "sponsorID": sponsor_id, "sponsorScale": 0.22, "logosAbove": True,
        "text": {"fillHex": "#FFFFFF", "strokeHex": "#000000", "outline": True, "textScale": 1.0, "scoreScale": 1.0,
                 "fontName": "Anton-Regular", "scoreBox": True, "scoreBoxHex": "#FFE600", "scoreFillHex": "#000000"},
    },
    "final": {"orientation": "verticalLeft", "mask": {"noOverlay": {}}, "showTitle": True, "separator": True},
    "gameDay": {"orientation": "horizontal", "mask": {"builtIn": {}}, "overlayHex": "#0A1E50", "photoMono": True},
    "player": {"orientation": "verticalLeft", "mask": {"builtIn": {}}, "title": "PLAYER OF THE MATCH",
               "text": {"fillHex": "#FFFFFF", "strokeHex": "#000000", "outline": True, "textScale": 1.0, "scoreScale": 1.0, "numberOpacity": 0.3,
                        "parts": {"last": {"fontName": "Anton-Regular", "scale": 1.0},
                                  "number": {"outlined": True}}}},
}
offsets = {
    "halftime|portrait4x5|title": {"dx": 0.0, "dy": -0.02},
    "halftime|portrait4x5|homeScore|horizontalA": {"dx": 0.01, "dy": 0.0},
    "player|portrait4x5|lastName": {"dx": 0.03, "dy": 0.0},
}
game_day = {home_id: {"logosVertical": False, "address": "Halle Ost, Ibbenbueren", "extraTexts": ["", "", "", ""],
                      "extraOn": [False, False, False, False], "namesMode": "below", "versusMode": "vs",
                      "styles": {"title": {"fillHex": "#FFFFFF", "tracking": 0.08, "uppercase": True, "icon": "basketball"}},
                      "offsets": {"portrait4x5|title": {"dx": 0, "dy": 0.01}}}}
player = {"firstName": "Max", "lastName": "Mustermann", "number": "35", "statCount": 4,
          "labels": ["PTS", "REB", "AST", "EFF", "STL", "BLK"], "values": ["22", "8", "5", "31", "", ""]}

manifest = {
    "created": "2026-12-22T10:00:00Z",
    "leagues": [{"id": league_id, "name": "Sample League", "sortOrder": 0, "icon": 3,
                 "teams": [{"id": home_id, "name": "Home Team", "city": "Home City", "logo": 0},
                           {"id": away_id, "name": "Away Team", "city": "Away City", "logo": 1}],
                 "settings": {"ScorePost.looks": b64(looks), "ScorePost.textOffsets": b64(offsets),
                              "ScorePost.gameDaySetups": b64(game_day), "ScorePost.player": b64(player)},
                 "gameDayDate": 1798020000.0, "homeTeam": home_id, "awayTeam": away_id}],
    "overlays": [], "sponsors": [{"id": sponsor_id, "name": "Sample Sponsor", "file": 2}], "icons": [], "fonts": [],
}
write_package("sample.scorepost", manifest, blobs)
m, b = read_package("sample.scorepost")
assert len(b) == 4 and m["blobSizes"] == [len(x) for x in b]
print("ok", len(b), "blobs")
