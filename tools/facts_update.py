"""Faktaöversyn (december 2026): skriver om assets/geo/countries.json med aktuella, kontrollerade uppgifter.

Källor:
- Folkmängd: Världsbanken (SP.POP.TOTL via datasets/population), senaste år. Kosovo: 2024 års folkräkning,
  Taiwan: inrikesministeriet 2025, Vatikanstaten: 2023.
- Yta: mledoze/countries (ODbL).
- Huvudstäder: kontrollerade mot mledoze/countries och nyheter 2026 (Ekvatorialguinea flyttade huvudstaden 3 jan 2026).
- Städer: stadens/kommunens invånare enligt landets senaste officiella statistik; i Norden tätort (sammanhängande
  bebyggelse) enligt SCB, SSB, Danmarks Statistik, Statistikcentralen och Hagstofa. Europa är kontrollerat land för land.
  Övriga länder: GeoNames (stad) med handrättningar. 0 = siffran visas inte (osäker eller saknas).
"""
import csv
import json
import math
import sys

GEO = sys.argv[1]
SRC = '/tmp/factsrc'

countries = json.load(open(f'{GEO}/countries.json'))
ml = {c['cca2']: c for c in json.load(open(f'{SRC}/countries.json'))}
gn = json.load(open(f'{SRC}/gnc/geonamescache/data/cities15000.json'))
gn_by = {}
for v in gn.values():
    gn_by.setdefault(v['countrycode'], []).append(v)

# ---------- Folkmängd ----------
pop = {}
for r in csv.DictReader(open(f'{SRC}/population.csv')):
    k, y = r['Country Code'], int(r['Year'])
    if k not in pop or y > pop[k][0]:
        pop[k] = (y, int(float(r['Value'])))
POP_FIX = {'XK': (2024, 1602515), 'TW': (2025, 23300000), 'VA': (2023, 882)}

LANG_FIX = {'AT': ['de'], 'CZ': ['cs'], 'XK': ['sq', 'sr'], 'CH': ['de', 'fr', 'it', 'rm']}

# ---------- Huvudstäder ----------
# (sv, lokalt namn, alternativa stavningar, lat, lon, invånare, anteckning)
CAPITAL_FIX = {
    'KZ': ('Astana', 'Астана', ['Nur-Sultan', 'Akmola'], 51.169, 71.449, 1423726,
           'Huvudstaden hette Nur-Sultan 2019–2022 men heter nu Astana igen.'),
    'PW': ('Ngerulmud', 'Ngerulmud', ['Melekeok'], 7.501, 134.624, 0,
           'Ngerulmud i delstaten Melekeok är huvudstad sedan 2006. Största ort är Koror.'),
    'BI': ('Gitega', 'Gitega', [], -3.427, 29.925, 135467,
           'Gitega är huvudstad sedan 2019. Bujumbura, den tidigare huvudstaden, är fortfarande största stad.'),
    'GQ': ('Ciudad de la Paz', 'Ciudad de la Paz', ['Oyala', 'Djibloho', 'Malabo'], 1.589, 10.823, 0,
           'Ciudad de la Paz är huvudstad sedan januari 2026. Den tidigare huvudstaden Malabo ligger på ön Bioko.'),
    'SZ': None,  # Mbabane behålls, se anteckning nedan
}
NOTE_FIX = {
    'PS': 'Palestina gör anspråk på Östra Jerusalem som huvudstad. De palestinska myndigheterna sitter i Ramallah.',
    'SZ': 'Mbabane är huvudstad och regeringens säte. Lobamba är kungligt och lagstiftande centrum.',
    'NR': 'Landet heter officiellt Republiken Naoero sedan 2026. Nauru har ingen officiell huvudstad – regeringen sitter i Yaren.',
}

# ---------- Städer ----------
# Europa (och några till): (sv, lokalt, invånare). Ordning = storlek.
C = {
    'SE': [('Stockholm', 'Stockholm', 1674720), ('Göteborg', 'Göteborg', 684932), ('Malmö', 'Malmö', 344906)],
    'NO': [('Oslo', 'Oslo', 1119478), ('Bergen', 'Bergen', 274589), ('Stavanger', 'Stavanger', 244378)],
    'DK': [('Köpenhamn', 'København', 1396508), ('Århus', 'Aarhus', 301049), ('Odense', 'Odense', 185480)],
    'FI': [('Helsingfors', 'Helsinki', 1360011), ('Tammerfors', 'Tampere', 359306), ('Åbo', 'Turku', 286957)],
    'IS': [('Reykjavík', 'Reykjavík', 244536), ('Keflavík', 'Keflavík', 22572), ('Akureyri', 'Akureyri', 20467)],
    'EE': [('Tallinn', 'Tallinn', 457572), ('Tartu', 'Tartu', 97759), ('Narva', 'Narva', 53424)],
    'LV': [('Riga', 'Rīga', 605273), ('Daugavpils', 'Daugavpils', 77799), ('Liepāja', 'Liepāja', 66737)],
    'LT': [('Vilnius', 'Vilnius', 607404), ('Kaunas', 'Kaunas', 305120), ('Klaipėda', 'Klaipėda', 159971)],
    'GB': [('London', 'London', 8945309), ('Birmingham', 'Birmingham', 1166049), ('Leeds', 'Leeds', 829413)],
    'IE': [('Dublin', 'Baile Átha Cliath', 1263219), ('Cork', 'Corcaigh', 222333), ('Limerick', 'Luimneach', 102287)],
    'FR': [('Paris', 'Paris', 2113705), ('Marseille', 'Marseille', 877215), ('Lyon', 'Lyon', 520774)],
    'BE': [('Bryssel', 'Brussel', 1249597), ('Antwerpen', 'Antwerpen', 536079), ('Gent', 'Gent', 269979)],
    'NL': [('Amsterdam', 'Amsterdam', 931298), ('Rotterdam', 'Rotterdam', 664311), ('Haag', 'Den Haag', 559458)],
    'LU': [('Luxemburg', 'Lëtzebuerg', 134697), ('Esch-sur-Alzette', 'Esch-sur-Alzette', 37000), ('Differdange', 'Differdange', 30000)],
    'DE': [('Berlin', 'Berlin', 3662381), ('Hamburg', 'Hamburg', 1851596), ('München', 'München', 1510378)],
    'AT': [('Wien', 'Wien', 2028399), ('Graz', 'Graz', 306068), ('Linz', 'Linz', 213557)],
    'CH': [('Zürich', 'Zürich', 443037), ('Genève', 'Genève', 203951), ('Basel', 'Basel', 173552)],
    'LI': [('Schaan', 'Schaan', 6100), ('Vaduz', 'Vaduz', 5800), ('Triesen', 'Triesen', 5300)],
    'PL': [('Warszawa', 'Warszawa', 1862402), ('Kraków', 'Kraków', 806201), ('Wrocław', 'Wrocław', 674132)],
    'CZ': [('Prag', 'Praha', 1384732), ('Brno', 'Brno', 400566), ('Ostrava', 'Ostrava', 283187)],
    'SK': [('Bratislava', 'Bratislava', 476922), ('Košice', 'Košice', 228249), ('Prešov', 'Prešov', 84324)],
    'HU': [('Budapest', 'Budapest', 1683000), ('Debrecen', 'Debrecen', 199000), ('Szeged', 'Szeged', 158000)],
    'SI': [('Ljubljana', 'Ljubljana', 296000), ('Maribor', 'Maribor', 97000), ('Celje', 'Celje', 38000)],
    'HR': [('Zagreb', 'Zagreb', 767131), ('Split', 'Split', 160577), ('Rijeka', 'Rijeka', 107964)],
    'BA': [('Sarajevo', 'Sarajevo', 275524), ('Banja Luka', 'Banja Luka', 185042), ('Tuzla', 'Tuzla', 110979)],
    'RS': [('Belgrad', 'Београд', 1681405), ('Novi Sad', 'Нови Сад', 368967), ('Niš', 'Ниш', 249501)],
    'ME': [('Podgorica', 'Podgorica', 179505), ('Nikšić', 'Nikšić', 65705), ('Bar', 'Bar', 45812)],
    'XK': [('Pristina', 'Prishtinë', 143469), ('Prizren', 'Prizren', 76850), ('Gjilan', 'Gjilan', 53279)],
    'AL': [('Tirana', 'Tiranë', 598176), ('Durrës', 'Durrës', 153614), ('Elbasan', 'Elbasan', 115101)],
    'MK': [('Skopje', 'Скопје', 526502), ('Kumanovo', 'Куманово', 98104), ('Bitola', 'Битола', 85164)],
    'BG': [('Sofia', 'София', 1248452), ('Plovdiv', 'Пловдив', 346893), ('Varna', 'Варна', 336505)],
    'RO': [('Bukarest', 'București', 1716961), ('Cluj-Napoca', 'Cluj-Napoca', 286598), ('Iași', 'Iași', 271692)],
    'MD': [('Chișinău', 'Chișinău', 567038), ('Tiraspol', 'Tiraspol', 0), ('Bălți', 'Bălți', 90954)],
    'UA': [('Kyiv', 'Київ', 2952301), ('Charkiv', 'Харків', 1421125), ('Odesa', 'Одеса', 1010537)],
    'BY': [('Minsk', 'Мінск', 1996553), ('Homel', 'Гомель', 501193), ('Hrodna', 'Гродна', 361115)],
    'RU': [('Moskva', 'Москва', 13149803), ('Sankt Petersburg', 'Санкт-Петербург', 5597763), ('Novosibirsk', 'Новосибирск', 1633851)],
    'GR': [('Aten', 'Αθήνα', 643452), ('Thessaloníki', 'Θεσσαλονίκη', 309617), ('Patras', 'Πάτρα', 170755)],
    'CY': [('Nicosia', 'Λευκωσία', 0), ('Limassol', 'Λεμεσός', 0), ('Larnaca', 'Λάρνακα', 0)],
    'MT': [('San Pawl il-Baħar', 'San Pawl il-Baħar', 32042), ('Birkirkara', 'Birkirkara', 24356), ('Mosta', 'Mosta', 22788)],
    'IT': [('Rom', 'Roma', 2755309), ('Milano', 'Milano', 1366155), ('Neapel', 'Napoli', 908082)],
    'SM': [('Serravalle', 'Serravalle', 11000), ('Borgo Maggiore', 'Borgo Maggiore', 6900), ('San Marino', 'Città di San Marino', 4000)],
    'VA': [('Vatikanstaten', 'Città del Vaticano', 882)],
    'MC': [('Monaco', 'Monaco', 38341)],
    'AD': [('Andorra la Vella', 'Andorra la Vella', 0), ('Escaldes-Engordany', 'Escaldes-Engordany', 0)],
    'ES': [('Madrid', 'Madrid', 3422416), ('Barcelona', 'Barcelona', 1702547), ('Valencia', 'València', 807693)],
    'PT': [('Lissabon', 'Lisboa', 545796), ('Sintra', 'Sintra', 385606), ('Vila Nova de Gaia', 'Vila Nova de Gaia', 304149)],
    # Utanför Europa: rättningar där GeoNames var fel eller missvisande
    'US': [('New York', 'New York', 8478072), ('Los Angeles', 'Los Angeles', 3878704), ('Chicago', 'Chicago', 2721308)],
    'BR': [('São Paulo', 'São Paulo', 11451999), ('Rio de Janeiro', 'Rio de Janeiro', 6211423), ('Brasília', 'Brasília', 2817068)],
    'MX': [('Mexico City', 'Ciudad de México', 9209944), ('Tijuana', 'Tijuana', 1922523), ('León', 'León', 1721215)],
    'AR': [('Buenos Aires', 'Buenos Aires', 3121707), ('Córdoba', 'Córdoba', 1505250), ('Rosario', 'Rosario', 0)],
    'CO': [('Bogotá', 'Bogotá', 7900000), ('Medellín', 'Medellín', 2620000), ('Cali', 'Cali', 2280000)],
    'BO': [('Santa Cruz de la Sierra', 'Santa Cruz de la Sierra', 0), ('El Alto', 'El Alto', 0), ('La Paz', 'La Paz', 0)],
    'CL': [('Santiago', 'Santiago', 0), ('Concepción', 'Concepción', 0), ('Valparaíso', 'Valparaíso', 0)],
    'PH': [('Quezon City', 'Lungsod Quezon', 2960048), ('Manila', 'Maynila', 1846513), ('Davao', 'Davao', 1776949)],
    'PK': [('Karachi', 'کراچی', 0), ('Lahore', 'لاہور', 0), ('Faisalabad', 'فیصل آباد', 0)],
    'SA': [('Riyadh', 'الرياض', 6924566), ('Jeddah', 'جدة', 3751722), ('Mekka', 'مكة', 2427924)],
    'TH': [('Bangkok', 'กรุงเทพมหานคร', 5588222), ('Nonthaburi', 'นนทบุรี', 251026), ('Pak Kret', 'ปากเกร็ด', 190272)],
    'TW': [('Nya Taipei', '新北', 4046000), ('Taichung', '臺中', 2850000), ('Kaohsiung', '高雄', 2730000)],
    'KE': [('Nairobi', 'Nairobi', 4397073), ('Mombasa', 'Mombasa', 1208333), ('Nakuru', 'Nakuru', 570674)],
    'KH': [('Phnom Penh', 'ភ្នំពេញ', 0), ('Siem Reap', 'សៀមរាប', 0), ('Battambang', 'បាត់ដំបង', 0)],
    'AO': [('Luanda', 'Luanda', 0), ('Huambo', 'Huambo', 0), ('Benguela', 'Benguela', 0)],
    'BH': [('Manama', 'المنامة', 0), ('Riffa', 'الرفاع', 0), ('Muharraq', 'المحرق', 0)],
    'KW': [('Kuwait', 'الكويت', 0), ('Al-Ahmadi', 'الأحمدي', 0), ('Hawalli', 'حولي', 0)],
    'QA': [('Doha', 'الدوحة', 0), ('Al-Rayyan', 'الريان', 0), ('Al-Wakrah', 'الوكرة', 0)],
    'LK': [('Colombo', 'කොළඹ', 561314), ('Dehiwala-Mount Lavinia', 'දෙහිවල-ගල්කිස්ස', 184468), ('Moratuwa', 'මොරටුව', 168280)],
    'GH': [('Accra', 'Accra', 0), ('Kumasi', 'Kumasi', 0), ('Tamale', 'Tamale', 0)],
    'UG': [('Kampala', 'Kampala', 0), ('Nansana', 'Nansana', 0), ('Kira', 'Kira', 0)],
    'SO': [('Mogadishu', 'Muqdisho', 0), ('Hargeisa', 'Hargeysa', 0), ('Bosaso', 'Boosaaso', 0)],
    'SS': [('Juba', 'Juba', 0), ('Wau', 'Wau', 0), ('Malakal', 'Malakal', 0)],
    'IQ': [('Bagdad', 'بغداد', 0), ('Mosul', 'الموصل', 0), ('Basra', 'البصرة', 0)],
    'EG': [('Kairo', 'القاهرة', 9606916), ('Alexandria', 'الإسكندرية', 5263000), ('Giza', 'الجيزة', 4367000)],
    'TT': [('Chaguanas', 'Chaguanas', 83516), ('San Fernando', 'San Fernando', 48838), ('Port of Spain', 'Port of Spain', 37074)],
    'MU': [('Port Louis', 'Port Louis', 0), ('Vacoas-Phoenix', 'Vacoas-Phoenix', 0), ('Beau Bassin-Rose Hill', 'Beau Bassin-Rose Hill', 0)],
    'GM': [('Serekunda', 'Serekunda', 0), ('Brikama', 'Brikama', 0), ('Banjul', 'Banjul', 0)],
    'SG': [('Singapore', 'Singapore', 6036900)],
    'BS': [('Nassau', 'Nassau', 0), ('Freeport', 'Freeport', 0)],
    'LC': [('Castries', 'Castries', 0), ('Gros Islet', 'Gros Islet', 0)],
    'GQ': [('Bata', 'Bata', 0), ('Malabo', 'Malabo', 0), ('Ebebiyín', 'Ebebiyín', 0)],
    'BI': [('Bujumbura', 'Bujumbura', 0), ('Gitega', 'Gitega', 0), ('Ngozi', 'Ngozi', 0)],
    'PW': [('Koror', 'Koror', 0)],
    'NR': [],
    'ZA': [('Johannesburg', 'Johannesburg', 4803262), ('Kapstaden', 'Cape Town', 4772846), ('Durban', 'eThekwini', 4239901)],
    'TJ': [('Dusjanbe', 'Душанбе', 0), ('Chudzjand', 'Хуҷанд', 0), ('Bochtar', 'Бохтар', 0)],
    'UZ': [('Tasjkent', 'Toshkent', 0), ('Namangan', 'Namangan', 0), ('Samarkand', 'Samarqand', 0)],
    'MN': [('Ulan Bator', 'Улаанбаатар', 0), ('Erdenet', 'Эрдэнэт', 0), ('Darchan', 'Дархан', 0)],
    'MA': [('Casablanca', 'الدار البيضاء', 0), ('Tanger', 'طنجة', 0), ('Fès', 'فاس', 0)],
    'PS': [('Gaza', 'غزة', 0), ('Hebron', 'الخليل', 0), ('Nablus', 'نابلس', 0)],
    'MY': [('Kuala Lumpur', 'Kuala Lumpur', 1982112), ('Johor Bahru', 'Johor Bahru', 858118), ('Ipoh', 'Ipoh', 759952)],
    'TR': [('Istanbul', 'İstanbul', 15701602), ('Ankara', 'Ankara', 5864049), ('İzmir', 'İzmir', 4493242)],
    'CN': [('Shanghai', '上海', 24874500), ('Peking', '北京', 21893095), ('Shenzhen', '深圳', 17494398)],
}
CAPITAL_POP = {'CH': 146000, 'VA': 882, 'LI': 5800, 'SM': 4000, 'MT': 5157, 'AD': 0, 'MC': 38341, 'MP': 0, 'NL': 931298,
               'TW': 2490000, 'US': 702250, 'BR': 2817068, 'CA': 1017449, 'AU': 466566,
               'ZA': 4040315, 'IN': 0, 'PK': 0, 'CY': 0, 'GM': 0, 'TT': 37074, 'MA': 0, 'LK': 0, 'PS': 0, 'IL': 0}

COORD = {'El Alto': (-16.504, -68.163), 'Schaan': (47.165, 9.509), 'Triesen': (47.107, 9.528),
         'Differdange': (49.524, 5.891), 'Serravalle': (43.969, 12.481), 'Borgo Maggiore': (43.942, 12.448)}

# ---------- Hjälpfunktioner ----------
def km(a_lat, a_lon, b_lat, b_lon):
    la1, lo1, la2, lo2 = map(math.radians, [a_lat, a_lon, b_lat, b_lon])
    return 6371 * math.acos(max(-1, min(1, math.sin(la1) * math.sin(la2) + math.cos(la1) * math.cos(la2) * math.cos(lo1 - lo2))))

def norm(s):
    import unicodedata
    return ''.join(ch for ch in unicodedata.normalize('NFD', s.lower()) if unicodedata.category(ch) != 'Mn').replace('-', ' ').replace("'", '')

def gn_find(iso, *names):
    keys = {norm(n) for n in names if n}
    best = None
    for v in gn_by.get(iso, []):
        cand = {norm(v['name'])} | {norm(a) for a in v.get('alternatenames', [])}
        if keys & cand and (best is None or v['population'] > best['population']):
            best = v
    return best

# Inhemsk skrift för uppläsning (ur GeoNames alternativnamn)
SCRIPTS = {
    'zh': [(0x4E00, 0x9FFF)], 'ja': [(0x3040, 0x30FF), (0x4E00, 0x9FFF)], 'ko': [(0xAC00, 0xD7AF)],
    'ru': [(0x0400, 0x04FF)], 'uk': [(0x0400, 0x04FF)], 'be': [(0x0400, 0x04FF)], 'bg': [(0x0400, 0x04FF)],
    'sr': [(0x0400, 0x04FF)], 'mk': [(0x0400, 0x04FF)], 'kk': [(0x0400, 0x04FF)], 'ky': [(0x0400, 0x04FF)],
    'tg': [(0x0400, 0x04FF)], 'mn': [(0x0400, 0x04FF)], 'ar': [(0x0600, 0x06FF)], 'fa': [(0x0600, 0x06FF)],
    'ur': [(0x0600, 0x06FF)], 'ps': [(0x0600, 0x06FF)], 'he': [(0x0590, 0x05FF)], 'el': [(0x0370, 0x03FF)],
    'hy': [(0x0530, 0x058F)], 'ka': [(0x10A0, 0x10FF)], 'th': [(0x0E00, 0x0E7F)], 'am': [(0x1200, 0x137F)],
    'ti': [(0x1200, 0x137F)], 'hi': [(0x0900, 0x097F)], 'ne': [(0x0900, 0x097F)], 'bn': [(0x0980, 0x09FF)],
    'km': [(0x1780, 0x17FF)], 'lo': [(0x0E80, 0x0EFF)], 'my': [(0x1000, 0x109F)], 'si': [(0x0D80, 0x0DFF)],
    'dv': [(0x0780, 0x07BF)], 'dz': [(0x0F00, 0x0FFF)],
}
def native(v, lang):
    rng = SCRIPTS.get(lang)
    if not rng or not v:
        return None
    for a in v.get('alternatenames', []):
        if a and all(any(lo <= ord(ch) <= hi for lo, hi in rng) or ch in ' -·' for ch in a):
            return a
    return None

def rec(sv, local, lat, lon, popv, alts=()):
    return dict(sv=sv, local=local if local and local != sv else (local or ''), alts=list(alts), lat=round(lat, 3), lon=round(lon, 3), pop=int(popv))

# Svenska namn: återanvänd befintliga (från Natural Earth/CLDR) när platsen är densamma
def existing_match(c, lat, lon, name):
    for x in (c.get('cities') or []) + ([c['capital']] if c.get('capital') else []):
        if km(x['lat'], x['lon'], lat, lon) < 4 or norm(x['sv']) == norm(name) or norm(x.get('local') or '') == norm(name):
            return x
    return None

SV_EXO = {'Moscow': 'Moskva', 'Saint Petersburg': 'Sankt Petersburg', 'Beijing': 'Peking', 'Cairo': 'Kairo',
          'Mexico City': 'Mexico City', 'Rome': 'Rom', 'Naples': 'Neapel', 'Tehran': 'Teheran', 'Baghdad': 'Bagdad',
          'Ho Chi Minh City': 'Ho Chi Minh-staden', 'Makkah': 'Mekka', 'Algiers': 'Alger', 'Tashkent': 'Tasjkent',
          'Kathmandu': 'Katmandu', 'Yangon': 'Rangoon', 'Ulan Bator': 'Ulan Bator', 'Addis Ababa': 'Addis Abeba',
          'Damascus': 'Damaskus', 'Aleppo': 'Aleppo', 'Bishkek': 'Bisjkek', 'Osh': 'Osj', 'Dushanbe': 'Dusjanbe',
          'Ashgabat': 'Asjchabad', 'Muscat': 'Muskat', 'Sanaa': 'Sanaa', 'Khartoum': 'Khartoum', 'Tripoli': 'Tripoli',
          'Kingston': 'Kingston', 'Havana': 'Havanna', 'Cape Town': 'Kapstaden', 'Mumbai': 'Mumbai', 'Delhi': 'Delhi',
          'Bengaluru': 'Bengaluru', 'Fes': 'Fès', 'Tangier': 'Tanger', 'Kandahār': 'Kandahar', 'Herāt': 'Herat',
          'Gyumri': 'Gjumri', 'Mazār-e Sharīf': 'Mazar-e Sharif', 'Herāt': 'Herat', 'Sumgayit': 'Sumqayıt', 'Ganja': 'Gəncə', 'Yerevan': 'Jerevan', 'Tbilisi': 'Tbilisi'}

UN = {m['cca2'] for m in ml.values() if m.get('unMember')} | {'XK', 'TW', 'VA', 'PS'}
stats = {'pop': 0, 'area': 0, 'cap': 0, 'cities': 0}
for c in countries:
    iso = c['iso']
    m = ml.get(iso)
    if iso == 'PS':
        c['sv'] = 'Palestina'
    if iso in UN:
        c['sovereign'] = True
        c['owner'] = ''
    # Folkmängd
    p = POP_FIX.get(iso) or (pop.get(m['cca3']) if m else None)
    if p:
        c['popYear'], c['pop'] = p
        stats['pop'] += 1
    # Officiella språk (mledoze, ISO 639-3 -> 639-1 där det finns)
    if m and m.get('languages'):
        import pycountry
        codes = []
        for c3 in m['languages']:
            l = pycountry.languages.get(alpha_3=c3)
            code = getattr(l, 'alpha_2', None) or c3
            if code not in codes:
                codes.append(code)
        codes = LANG_FIX.get(iso, codes)
        if c.get('lang') in codes:
            codes.remove(c['lang']); codes.insert(0, c['lang'])
        c['langs'] = codes
    # Yta (km²) – Monaco och andra små får decimaler
    if m and m.get('area'):
        a = float(m['area'])
        c['area'] = round(a, 2) if a < 100 else int(round(a))
        stats['area'] += 1
    # Huvudstad
    if iso in CAPITAL_FIX and CAPITAL_FIX[iso]:
        sv, local, alts, lat, lon, pp, note = CAPITAL_FIX[iso]
        c['capital'] = rec(sv, local, lat, lon, pp, alts)
        c['capitalNote'] = note
        stats['cap'] += 1
    if iso in NOTE_FIX:
        c['capitalNote'] = NOTE_FIX[iso]
    lang = c.get('lang', 'en')
    # Städer
    if iso in C:
        out = []
        for sv, local, pp in C[iso]:
            ex = existing_match(c, 0, 0, sv)
            v = gn_find(iso, local, sv)
            if v is None and ex is None:
                # sista utväg: GeoNames på engelska namnet
                v = gn_find(iso, sv.replace('Mexico City', 'Mexico City'))
            if v is None and ex is None and sv in COORD:
                v = dict(latitude=COORD[sv][0], longitude=COORD[sv][1], name=sv)
            if v is None and ex is None:
                print('SAKNAR KOORDINATER', iso, sv); continue
            lat = v['latitude'] if v else ex['lat']
            lon = v['longitude'] if v else ex['lon']
            alts = sorted({a for a in ([v['name']] if v else []) + (ex['alts'] if ex else []) if a not in (sv, local)})[:4]
            out.append(rec(sv, local, lat, lon, pp, alts))
        c['cities'] = out
        stats['cities'] += 1
    elif c['sovereign'] or c.get('cities'):
        # GeoNames (stad), förorter/stadsdelar inom 12 km från en större stad räknas inte
        xs = sorted(gn_by.get(iso, []), key=lambda v: -v['population'])[:40]
        keep = []
        for x in xs:
            if any(km(x['latitude'], x['longitude'], k['latitude'], k['longitude']) < 12 and k['population'] > x['population'] for k in keep):
                continue
            keep.append(x)
            if len(keep) == 3:
                break
        out = []
        for x in keep:
            ex = existing_match(c, x['latitude'], x['longitude'], x['name'])
            sv = ex['sv'] if ex else SV_EXO.get(x['name'], x['name'])
            local = (ex['local'] if ex and ex.get('local') else None) or native(x, lang) or ''
            out.append(rec(sv, local, x['latitude'], x['longitude'], x['population'],
                           [a for a in ([x['name']] + (ex['alts'] if ex else [])) if a not in (sv, local)][:4]))
        if out:
            c['cities'] = out
    # Huvudstadens invånare: samma siffra som i stadslistan, annars GeoNames/handrättning
    cap = c.get('capital')
    if cap:
        same = next((x for x in c.get('cities', []) if norm(x['sv']) == norm(cap['sv']) or km(x['lat'], x['lon'], cap['lat'], cap['lon']) < 8), None)
        if iso in CAPITAL_POP:
            cap['pop'] = CAPITAL_POP[iso]
        elif same is not None:
            cap['pop'] = same['pop']
        elif not (iso in CAPITAL_FIX and CAPITAL_FIX[iso]):
            v = gn_find(iso, cap.get('local'), cap['sv'], *cap.get('alts', []))
            cap['pop'] = v['population'] if v else 0

json.dump(countries, open(f'{GEO}/countries.json', 'w'), ensure_ascii=False, separators=(',', ':'))
print(stats)
