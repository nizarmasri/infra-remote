"""Clean English names for IRext air-conditioner brands.

IRext stores a Chinese name, a Traditional Chinese name and an often empty or pinyin `name_en`.
NAMES maps the Chinese `name` to the English display name. Where a Chinese name is the
established Chinese name of a known international brand (e.g. 丰臣 = Toyotomi, 乐信 = Rasonic,
飞歌 = Philco, 国际 = National) the brand is used; where it is a domestic brand without an
established Latin name, the pinyin is used (written as one word, like the brands do themselves).
Uncertain foreign-brand guesses were deliberately avoided: pinyin is honest, a wrong brand is not.
The Chinese names are passed along as aliases.
"""
import re

NAMES = {
    "三菱": "Mitsubishi",
    "三菱电机": "Mitsubishi Electric",
    "三菱重工": "Mitsubishi Heavy Industries",
    "海尔": "Haier", "格力": "Gree", "三洋": "Sanyo", "美的": "Midea", "长虹": "Changhong",
    "格兰仕": "Galanz", "海信": "Hisense", "乐华": "ROWA", "松下": "Panasonic",
    "万士益": "MAXE", "内田": "Neitian", "志高": "Chigo", "东元": "TECO", "歌林": "Kolin",
    "蓝波": "Lanbo", "华凌": "Hualing", "奥克斯": "AUX", "春兰": "Chunlan", "声宝": "Sampo",
    "科龙": "Kelon", "LG 乐金": "LG", "夏普": "Sharp", "澳柯玛": "AUCMA", "开利": "Carrier",
    "华高": "Huagao", "迎燕": "Yingyan", "威力": "Weili", "TCL": "TCL", "大金": "Daikin",
    "日立": "Hitachi", "月兔": "Yuetu", "Fujiaire": "Fujiaire", "Armcor": "Armcor",
    "伊莱克斯": "Electrolux", "惠而浦": "Whirlpool", "禾联": "Heran", "扬子": "YAIR",
    "长岭": "Changling", "富士通": "Fujitsu", "汇丰": "Huifeng", "约克": "York", "新科": "Shinco",
    "FUNIKI": "Funiki", "Godrej": "Godrej", "Doctor": "Doctor", "Oak": "Oak", "珍宝": "Zhenbao",
    "东芝": "Toshiba", "高路华": "Conrowa", "以莱特": "Yilaite", "小天鹅": "Little Swan",
    "万家乐": "Wanjiale", "吉普生": "Gibson", "Elba": "Elba", "Homsys": "Homsys",
    "汉普顿": "Hampton", "KelVinator": "Kelvinator", "将军": "O General", "Niso": "Niso",
    "Yamatsu": "Yamatsu", "Whisen": "Whisen", "Lvt": "LVT", "Sears": "Sears",
    "舒适艾尔": "Shushiaier", "熙尔仕楷模": "Sears Kenmore", "Bosko": "Bosko", "Sampo": "Sampo",
    "三星": "Samsung", "飞利浦": "Philips", "熊猫": "Panda", "东宝": "Dongbao",
    "创华": "Chuanghua", "东澳": "Dongao", "法兰宝": "Falanbao", "上菱": "Shangling",
    "新飞": "Frestec", "Klimatair": "Klimatair", "阿玛纳": "Amana", "北极星": "Beijixing",
    "Croma": "Croma", "大岛": "Dadao", "Central Air": "Central Air", "Clima Smart": "Clima Smart",
    "浦路威": "Puluwei", "Intertherm": "Intertherm", "Kiowa": "Kiowa",
    "幻想曲电器": "Huanxiangqu", "Hesstar": "Hesstar", "美歌": "Meige", "MDV": "MDV",
    "乐士": "Leshi", "Komeco": "Komeco", "永安": "Yongan", "Simplicity": "Simplicity",
    "Payne": "Payne", "Sumikura": "Sumikura", "Springer": "Springer",
    "Saunier duval": "Saunier Duval", "世纪": "Shiji", "丰臣": "Toyotomi", "Chofu": "Chofu",
    "丹比": "Danby", "Singer": "Singer", "塔迪兰": "Tadiran", "Uni-air": "Uni-Air",
    "米勒": "Mile", "拍得丽": "Paideli", "康佳": "Konka", "双鹿": "Shuanglu", "波尔卡": "Boerka",
    "大宇": "Daewoo", "彩星": "Caixing", "波士高": "Boshigao", "日电": "Xinridian",
    "爱特": "Aite", "迪帕尔": "Dipal", "冬夏": "Dongxia", "东新宝": "Dongxinbao",
    "格阳": "Geyang", "光大": "Guangda", "江成": "Jiangcheng", "金鹿": "Jinlu",
    "吉川": "Jichuan", "科尔": "Keer", "科明": "Keming", "朗歌": "Langge", "美典": "Meidian",
    "名亿": "Mingyi", "天元": "Tianyuan", "同益": "Tongyi", "夏洋": "Xiayang",
    "东洋汇丰": "Toyo", "Amcor": "Amcor", "格威尔": "Geweier", "奥力": "Aoli", "澳科": "Aoke",
    "飞鹿": "Feilu", "波乐": "Bole", "华宝": "Huabao", "稻田": "Daotian", "先科": "SAST",
    "格尔": "Geer", "大金星": "Dajinxing", "古桥": "Guqiao", "杰士达": "Jmstar",
    "金松": "Jinsong", "康丽": "Kangli", "国际": "National", "三钻": "Sanzuan",
    "帅康": "Shuaikang", "雾峰": "Wufeng", "小鸭": "Xiaoya", "西冷": "Xileng", "耀马": "Yaoma",
    "Uni-Atr": "Uni-Atr", "索伊": "Suoyi", "康利": "Kangli", "Blue Star": "Blue Star",
    "白雪": "Baixue", "飞歌": "Philco", "长飞": "Changfei", "长风": "Changfeng",
    "金星": "Jinxing", "盾安": "Dunan", "华美": "Huamei", "黄河": "Huanghe", "美灵": "Meiling",
    "日江": "Rijiang", "绅宝": "Shenbao", "万宝": "Wanbao", "威特利": "Vately",
    "星河": "Xinghe", "利凯尔": "Likaier", "帅宝": "Shuaibao", "凉宇": "Liangyu",
    "Akira": "Akira", "宜科": "Yike", "爱德龙": "Aidelong", "现代": "Hyundai", "美博": "Meibo",
    "康拜恩": "Combine", "美菱": "Meiling", "爱家乐": "Aijiale", "华菱": "Hansa",
    "北京京电": "Beijing Jingdian", "博世": "Bosch", "华科": "Huake", "佳乐": "Jiale",
    "金北京": "Jinbeijing", "麦克维": "Macwhite", "日彩": "Ricai", "胜风": "Shengfeng",
    "双菱": "Shuangling", "天津": "Tianjin", "金达": "Jinda", "中意": "Zhongyi",
    "佐丹": "Zuodan", "长谷": "Changgu", "惠康": "HiCon", "Nikko": "Nikko", "Kris": "Kris",
    "森宝": "Senbao", "Saijo-Denki": "Saijo Denki", "Alpin": "Alpin", "Ojun": "Ojun",
    "Tadiair": "Tadiair", "特灵": "Trane", "麦克维尔": "McQuay", "Voltas": "Voltas",
    "Jiangnan": "Jiangnan", "Videocon": "Videocon", "阪神": "Hanshin", "高士达": "Gaoshida",
    "维友康": "Weiyoukang", "新禾": "Neoka", "奇迪": "Qidi", "山星": "Shanxing",
    "Loben-Sebo": "Loben-Sebo", "Belcor-Classic": "Belcor-Classic", "Opal": "Opal",
    "Starway": "Starway", "Amico": "Amico", "申花": "Shenhua", "迪泰尔": "Detail",
    "Gibson": "Gibson", "福奈": "Funai", "金三洋": "Jensany", "创维": "Skyworth",
    "乐信": "Rasonic", "Topaire": "Topaire", "Hommer": "Hommer", "扎米尔": "Zamil",
    "雪花": "Xuehua", "IGC": "IGC", "阳光": "Yangguang", "三垦": "Sanken", "国菱": "Guoling",
    "莎普罗": "Saporo", "冰点": "Frost", "艾普顿": "Apton", "惠威": "HiVi", "太一": "Taiitsu",
}

# Brands that are not real manufacturers.
SKIP = {"样例"}  # "sample"

_CJK = re.compile(r"[\u3000-\u9fff\uf900-\ufaff]")


def english(name, name_en, name_tw):
    """-> (display name, aliases)."""
    disp = NAMES.get(name)
    if not disp:
        en = (name_en or "").strip()
        if en and not _CJK.search(en):
            disp = en if (en.isupper() and len(en) <= 5) else " ".join(
                w[:1].upper() + w[1:].lower() for w in en.split())
        else:
            disp = name_tw or name
    aliases = []
    for a in (name, name_tw, name_en):
        a = (a or "").strip()
        if a and a != disp and a not in aliases:
            aliases.append(a)
    return disp, aliases
