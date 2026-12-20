"""Brand canonicalisation (display names, slugs, aliases) and curated per-category popularity."""
from __future__ import annotations

import re
import unicodedata

# alias key (lower-case alphanumerics) -> canonical display name
_ALIASES = """
LG: lg, lgelectronics, goldstar, lggoldstar, lge, lgtv
Samsung: samsung, samsungelectronics, samsungtv
Sony: sony, sonytv, sonybravia, bravia
Panasonic: panasonic, matsushita, national, nationalpanasonic, panasonictv, viera
Philips: philips, philipstv, philipstpvision, tpvision
TCL: tcl, tcltv
Hisense: hisense, hisensetv
Xiaomi: xiaomi, mi, mitv, xiaomimi, redmi, xiaomimitv, mibox
Vizio: vizio
Sharp: sharp, sharpaquos, aquos
Toshiba: toshiba
JVC: jvc, jvckenwood, victor
Hitachi: hitachi
Grundig: grundig
Telefunken: telefunken
Thomson: thomson
Insignia: insignia, nsignia
Haier: haier
Skyworth: skyworth, coocaa
Changhong: changhong, changhongtv
Konka: konka, kongka
Amazon: amazon, firetv, amazonfiretv, amazonfire, firestick
Apple: apple, appletv
Google: google, chromecast, googletv, chromecastwithgoogletv
Roku: roku
Nvidia: nvidia, nvidiashield, shield
Microsoft: microsoft, xbox
Harman Kardon: harmankardon, harmanandkardon
Bang & Olufsen: bangolufsen, bangandolufsen, bo, beo
Dish Network: dishnetwork, dish, echostar, dishnet
DirecTV: directv
Bell: bell, bellexpressvu, expressvu, bellcanada
Xfinity: xfinity, comcast, comcastxfinity
GE: ge, generalelectric
TiVo: tivo
Humax: humax
Element: element, elementelectronics
Westinghouse: westinghouse
Sceptre: sceptre
RCA: rca
Onn: onn, onntv
Mitsubishi: mitsubishi, mitsubishielectric
Daewoo: daewoo, deawoo
Akai: akai
Sanyo: sanyo
Funai: funai
Magnavox: magnavox
Emerson: emerson, emeson
Polaroid: polaroid
Blaupunkt: blaupunkt
Loewe: loewe
Metz: metz
Bush: bush
Alba: alba
Logik: logik
Finlux: finlux
Vestel: vestel
Beko: beko
Nokia: nokia
OnePlus: oneplus
Realme: realme
Vu: vu, vutelevisions, vutv
Micromax: micromax
Videocon: videocon
Onida: onida, oneida
BPL: bpl
Kodak: kodak
iFFALCON: iffalcon, ffalcon
Sansui: sansui
Pioneer: pioneer
BenQ: benq
Acer: acer
AOC: aoc
ViewSonic: viewsonic
Dell: dell
HP: hp, hewlettpackard
Lenovo: lenovo
Huawei: huawei
Epson: epson
Optoma: optoma, optpma
XGIMI: xgimi
Anker Nebula: nebula, ankernebula, anker
InFocus: infocus
Vivitek: vivitek
Canon: canon
Casio: casio
NEC: nec
Bose: bose
Yamaha: yamaha
JBL: jbl
Sonos: sonos
Denon: denon
Marantz: marantz
Polk Audio: polkaudio, polk
Klipsch: klipsch
Edifier: edifier
Creative: creative, creativelabs
Logitech: logitech
Kenwood: kenwood
Technics: technics
Cambridge Audio: cambridgeaudio
Onkyo: onkyo
Integra: integra
NAD: nad
Arcam: arcam
Rotel: rotel
Teac: teac
Aiwa: aiwa
Dyson: dyson
Honeywell: honeywell
Vornado: vornado
Lasko: lasko
De'Longhi: delonghi
Midea: midea
AUX: aux
Gree: gree
Hunter: hunter, hunterfan
Hampton Bay: hamptonbay
Havells: havells
Crompton: crompton, cromptongreaves
Usha: usha
Bajaj: bajaj
Orient: orient, orientelectric
Rowenta: rowenta
Black+Decker: blackdecker, blackanddecker
Bionaire: bionaire
Holmes: holmes
Duux: duux
Tefal: tefal
Severin: severin
Tristar: tristar
Princess: princess
Cecotec: cecotec
Orbegozo: orbegozo
Taurus: taurus
Dreo: dreo
Levoit: levoit
Smartmi: smartmi
Coway: coway
Sky: sky, skyq, skyuk, skyplus
Foxtel: foxtel
DStv: dstv, multichoice
Arris: arris
Motorola: motorola
Cisco: cisco
Scientific Atlanta: scientificatlanta
Technicolor: technicolor
Kaon: kaon
Strong: strong
Formuler: formuler
Infomir MAG: mag, infomir, infomirmag
Dreambox: dreambox
Vu+: vuplus
Amino: amino
ZTE: zte
Orange: orange
Freebox: freebox, free
Bouygues Telecom: bouygues, bouyguestelecom
SFR: sfr
Telenet: telenet
Ziggo: ziggo
Tata Play: tataplay, tatasky
Airtel: airtel, airteldigitaltv
Dish TV: dishtv
d2h: d2h, videcond2h
Sun Direct: sundirect
Starsat: starsat
Echolink: echolink
Supersonic: supersonic
Proscan: proscan
Seiki: seiki
Hyundai: hyundai
Kogan: kogan
Bauhn: bauhn
Linsar: linsar
Cello: cello
Digihome: digihome
Luxor: luxor
Technika: technika
Walton: walton
Singer: singer
Noblex: noblex
BGH: bgh
Philco: philco
Semp: semp, semptoshiba
CCE: cce
Multilaser: multilaser
Nikai: nikai
Super General: supergeneral
Arcelik: arcelik
Sencor: sencor
Orion: orion
Manta: manta
Kiano: kiano
Kruger&Matz: krugermatz, krugerandmatz, krugerampmatz
Dyon: dyon
Medion: medion
Hannspree: hannspree
Hyundai: hyundai
Infinix: infinix
Itel: itel
Motorola: motorola
Coby: coby
Durabrand: durabrand
Apex: apex, apexdigital
Sylvania: sylvania
Zenith: zenith
Quasar: quasar
Curtis: curtis
Hannspree: hannspree
Mystery: mystery
Erisson: erisson
BBK: bbk
Supra: supra
Rubin: rubin
Horizont: horizont
Vityaz: vityaz
Shivaki: shivaki
DEXP: dexp
Polar: polar
Prestigio: prestigio
Dexp: dexp
Leeco: leeco, letv, leeco letv
Whaley: whaley
PPTV: pptv
KTC: ktc
HKC: hkc
Panda: panda
Kolin: kolin
Sampo: sampo
Tatung: tatung
Chimei: chimei
Heran: heran
TECO: teco
Prima: prima
Rowa: rowa
Aoc: aoc
Viewsonic: viewsonic
Wanbo: wanbo
Yaber: yaber
Vankyo: vankyo
Dangbei: dangbei
Formovie: formovie
AAXA: aaxa
Apeman: apeman
Groview: groview
Christie: christie
Barco: barco
Sim2: sim2
Runco: runco
Elmo: elmo
Lumens: lumens
Boxlight: boxlight
Mustek: mustek
Majority: majority
Altec Lansing: alteclansing
Teufel: teufel
Canton: canton
Nakamichi: nakamichi
Sherwood: sherwood
Harman: harman
Anthem: anthem
McIntosh: mcintosh
Cyrus: cyrus
Musical Fidelity: musicalfidelity
Rega: rega
Naim: naim
Hama: hama
Auna: auna
Lenco: lenco
Roberts: roberts
Tivoli: tivoli
Vieta: vieta
Energy Sistem: energysistem
Fenda: fenda, fandd, fd
Zebronics: zebronics
boAt: boat
Mivi: mivi
Sonodyne: sonodyne
Philips Hue: philipshue
Hampton: hampton
Minka Aire: minkaaire, minka
Westinghouse: westinghouse
Atomberg: atomberg
Pelonis: pelonis
Seville Classics: sevilleclassics
Ozeri: ozeri
Lifesmart: lifesmart
Costway: costway
Comfort Zone: comfortzone
Air King: airking
Amazon Basics: amazonbasics
Meaco: meaco
Klarstein: klarstein
Mitsubishi: mitsubishi, mitsubushi, mitsubishielectric
10moons: 10moons, tenmoons
GoVideo: govideo
Western Digital: westerndigital, wd, wdtv
Theta Digital: thetadigital, theta, thetadspro
Classe: classe, classeaudio
Bowers & Wilkins: bowerswilkins, bowersandwilkins, bandw
Fosi Audio: fosiaudio, fosi, fossiaudio
Grundig: grunding
McIntosh: mcintosh, macintosh
Anthem: anthem, anthemav
SiriusXM: siriusxm, sirius
Integra: integra, onkyointegra
Orbegozo: orbegozo, orbrgozo
Seville Classics: sevilleclassics, seville, servilleclassics
SilverCrest: silvercrest
AlohaBreeze: alohabreeze, aloha
Element: element, elements
BaiLe: baile, baileb
Syntax-Brillian: syntaxbrillian, syntax
Kanto: kanto, kantoyu
"""

CANON = {}
for line in _ALIASES.strip().splitlines():
    name, _, keys = line.partition(":")
    for k in keys.split(","):
        k = k.strip().replace(" ", "")
        if k:
            CANON.setdefault(k, name.strip())

# Brand folders that are not device brands (universal remotes, placeholders) -> dropped.
JUNK = {
    "unknown", "generic", "universal", "misc", "miscellaneous", "various", "other", "others", "oneforall",
    "remote", "remotes", "test", "noname", "china", "chinese", "unbranded", "diy", "universalremote",
    "universalremotecontrol", "urc", "meliconi", "vivanco", "remotec", "logitechharmony", "harmony",
    "sofabaton", "broadlink", "tuya", "none", "na", "default", "sample", "example", "template", "irblaster",
    "ircodes", "custom", "learned", "brand", "nobrand", "nonamebrand", "aliexpress", "amazonbrand", "",
    "universaltvremotes", "tvbgone", "flipper", "flipperzero", "ir", "lirc", "mceusb", "mce", "windowsmediacenter",
    "hauppauge", "avermedia", "pinnaclesystems", "pinnacle", "terratec", "leadtek", "kworld", "technotrend",
    "asus", "msi", "gigabyte", "ati", "streamzap", "imon", "soundgraph", "xbmc", "creativelabs_remote",
    # not device brands (docs/review/tv-data-audit.md M9)
    "android", "hotels", "hotel", "brandunknown", "genericunknownbrand", "unknownbrand", "uei", "us",
    "supersqny", "ir4ps3", "dueros", "dollartecbt5ampboard", "dollartec",
}


def key_of(name: str) -> str:
    s = unicodedata.normalize("NFKD", name).encode("ascii", "ignore").decode().lower()
    s = s.replace("+", "plus") if s.strip().endswith("+") and len(s) > 3 else s
    return re.sub(r"[^a-z0-9]", "", s)


def _smart_case(name: str) -> str:
    words = re.split(r"(\s+|-)", name.strip())
    out = []
    for w in words:
        if not w or w.isspace() or w == "-":
            out.append(w)
            continue
        if w.isupper() and len(w) <= 4:
            out.append(w)               # JVC, TCL, AOC, BBK
        elif w.isupper() or w.islower():
            out.append(w[:1].upper() + w[1:].lower())
        else:
            out.append(w)               # mixed case kept (e.g. "SkyQ", "iFFALCON")
    return "".join(out)


def canonical(raw: str):
    """Returns (display name, slug) or None for junk."""
    name = raw.replace("_", " ").strip()
    name = re.sub(r"\s+", " ", name)
    # Strip trailing generic words: "Sony TV", "Samsung Electronics", "Sharp Corp".
    stripped = re.sub(r"(?i)\s+(tv|tvs|electronics|corporation|corp|inc|ltd|co|gmbh|group|remote|remotes)\.?$",
                      "", name).strip() or name
    k = key_of(stripped)
    if k in JUNK or key_of(name) in JUNK or not k or k.isdigit() or len(k) < 2:
        return None
    disp = CANON.get(k) or CANON.get(key_of(name))
    if not disp:
        disp = _smart_case(stripped)
    slug = re.sub(r"[^a-z0-9]+", "-", unicodedata.normalize("NFKD", disp).encode("ascii", "ignore")
                  .decode().lower().replace("+", " plus").replace("&", " and ")).strip("-")
    return disp, slug or k


# ------------------------------------------------------------------ popularity (curated)
# Globally best-known brands first, then regional majors. Rank r gets popularity 1000 - 5 * r.

POPULAR = {
    "tv": """Samsung, LG, Sony, TCL, Hisense, Xiaomi, Panasonic, Philips, Sharp, Toshiba, Vizio, Haier,
        Skyworth, Grundig, Telefunken, Thomson, JVC, Hitachi, Insignia, Roku, Amazon, Element, Westinghouse,
        RCA, Onn, Sanyo, Changhong, Konka, Funai, Magnavox, Emerson, Polaroid, Akai, Blaupunkt, Medion, Loewe,
        Bush, Finlux, Vestel, Beko, Metz, Nokia, OnePlus, Realme, Vu, Micromax, Videocon, Onida, BPL, Kodak,
        iFFALCON, Sansui, Daewoo, Aiwa, Pioneer, Mitsubishi, NEC, BenQ, Acer, AOC, ViewSonic, Dell, HP, Lenovo,
        Huawei, Motorola, Infinix, Sceptre, Proscan, Seiki, Supersonic, Hyundai, Kogan, Bauhn, Linsar, Logik,
        Alba, Cello, Digihome, Luxor, Technika, Walton, Singer, Noblex, BGH, Philco, Semp, CCE, Multilaser,
        Nikai, Super General, Arcelik, Sencor, Orion, Strong, Manta, Kiano, Dyon, Hannspree, Zenith, Sylvania,
        Apex, Coby, Durabrand, Curtis, Quasar, GE, Mystery, Erisson, BBK, Supra, DEXP, Polar, Rubin, Horizont,
        Shivaki, Prestigio, Leeco, Whaley, KTC, HKC, Panda, Kolin, Sampo, Tatung, Chimei, Heran, TECO, Itel""",
    "box": """Roku, Amazon, Apple, Google, Xiaomi, Nvidia, Sony, Samsung, LG, Panasonic, Philips, Microsoft,
        Sky, Xfinity, DirecTV, Dish Network, TiVo, Humax, Arris, Motorola, Cisco, Scientific Atlanta,
        Technicolor, Pioneer, Toshiba, Denon, Onkyo, Yamaha, Magnavox, Funai, JVC, Sharp, Hitachi, Bell,
        Foxtel, DStv, Freebox, Orange, Bouygues Telecom, SFR, Telenet, Ziggo, Tata Play, Airtel, Dish TV, d2h,
        Sun Direct, Kaon, Strong, Formuler, Infomir MAG, Dreambox, Vu+, Amino, ZTE, Huawei, Thomson,
        Starsat, Echolink, Emerson, Sanyo, RCA, Insignia, Daewoo, Akai, Aiwa, GE, Zenith, Hisense, TCL""",
    "projector": """Epson, BenQ, Optoma, ViewSonic, Sony, LG, Samsung, XGIMI, Anker Nebula, Acer, NEC, Panasonic,
        Hitachi, Canon, Vivitek, InFocus, Dell, Casio, Sharp, Mitsubishi, JVC, Xiaomi, Philips, Hisense,
        Wanbo, Yaber, Vankyo, Dangbei, Formovie, AAXA, Apeman, Groview, Christie, Barco, Sim2, Runco, Elmo,
        Lumens, Boxlight, Toshiba, Sanyo, Ricoh, Lenovo, HP, Asus""",
    "audio": """Sony, Samsung, LG, Bose, Yamaha, JBL, Sonos, Denon, Onkyo, Pioneer, Marantz, Harman Kardon,
        Philips, Panasonic, Polk Audio, Vizio, TCL, Hisense, Xiaomi, Klipsch, Edifier, Creative, Logitech,
        Sharp, Kenwood, JVC, Technics, Cambridge Audio, NAD, Arcam, Rotel, Integra, Anthem, Bang & Olufsen,
        Teufel, Canton, Nakamichi, Majority, Roku, Insignia, Hitachi, Aiwa, Teac, Sherwood, Altec Lansing,
        Sanyo, Akai, Grundig, Blaupunkt, McIntosh, Rega, Naim, Cyrus, Musical Fidelity, Auna, Lenco, Roberts,
        Tivoli, Energy Sistem, Fenda, Zebronics, boAt, Mivi, Sonodyne, Harman, Medion, Thomson, Toshiba""",
    "fan": """Dyson, Xiaomi, Honeywell, Vornado, Lasko, Rowenta, De'Longhi, Philips, Midea, Gree, Haier,
        Panasonic, Hunter, Hampton Bay, Minka Aire, Westinghouse, Orient, Havells, Crompton, Usha, Bajaj,
        Atomberg, Black+Decker, Bionaire, Holmes, Duux, Meaco, Princess, Tefal, Severin, Tristar, Sencor,
        Taurus, Orbegozo, Cecotec, Klarstein, Levoit, Coway, Sharp, Hisense, TCL, Pelonis, Dreo, Smartmi,
        Seville Classics, Ozeri, Lifesmart, Costway, Comfort Zone, Air King, Amazon Basics""",
}

POPULARITY = {}
for _cat, _lst in POPULAR.items():
    d = {}
    for i, n in enumerate([x.strip() for x in _lst.split(",") if x.strip()]):
        d.setdefault(n, 1000 - 5 * i)
    POPULARITY[_cat] = d


def popularity(cat: str, display: str) -> int:
    return POPULARITY.get(cat, {}).get(display, 0)
