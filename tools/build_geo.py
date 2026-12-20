"""Bygger geografidata för Glosor-appen ur Natural Earth (public domain) + CLDR (via Babel).

Utdata i assets/geo/:
  countries.json  – metadata per land (svenska namn, huvudstad, städer, fakta, grannar, region)
  shapes.bin      – landgränser (förenklade), int16 lon/lat * 100
  features.json   – älvar, sjöar, bergskedjor och toppar (förenklade)
"""
import json, struct, sys, math, os, collections
from shapely.geometry import shape, mapping, Polygon, MultiPolygon, LineString, MultiLineString
from shapely.ops import unary_union
from babel import Locale

SRC = '/tmp/geo_src'
OUT = sys.argv[1]
os.makedirs(OUT, exist_ok=True)

def load(name): return json.load(open(f'{SRC}/{name}.geojson'))['features']

CONT_SV = {'Europe': 'Europa', 'Asia': 'Asien', 'Africa': 'Afrika', 'North America': 'Nordamerika',
           'South America': 'Sydamerika', 'Oceania': 'Oceanien', 'Antarctica': 'Antarktis'}
SUB_SV = {
    'Western Asia': 'Västasien', 'Southern Asia': 'Sydasien', 'South-Eastern Asia': 'Sydostasien', 'Eastern Asia': 'Östasien',
    'Central Asia': 'Centralasien', 'Northern Africa': 'Nordafrika', 'Western Africa': 'Västafrika', 'Middle Africa': 'Centralafrika',
    'Eastern Africa': 'Östafrika', 'Southern Africa': 'Södra Afrika', 'Northern America': 'Norra Nordamerika',
    'Central America': 'Centralamerika', 'Caribbean': 'Karibien', 'South America': 'Sydamerika',
    'Australia and New Zealand': 'Australien och Nya Zeeland', 'Melanesia': 'Melanesien', 'Micronesia': 'Mikronesien',
    'Polynesia': 'Polynesien', 'Antarctica': 'Antarktis', 'Seven seas (open ocean)': 'Öar i oceanerna',
}
# Europa delas in som i svenska skolböcker
EUROPE = {
    'Norden': ['SE', 'NO', 'DK', 'FI', 'IS'],
    'Baltikum': ['EE', 'LV', 'LT'],
    'Brittiska öarna': ['GB', 'IE'],
    'Västeuropa': ['FR', 'BE', 'NL', 'LU', 'MC'],
    'Centraleuropa': ['DE', 'AT', 'CH', 'LI', 'PL', 'CZ', 'SK', 'HU'],
    'Sydeuropa': ['ES', 'PT', 'AD', 'IT', 'SM', 'VA', 'MT', 'GR', 'CY'],
    'Balkan': ['SI', 'HR', 'BA', 'RS', 'ME', 'MK', 'AL', 'XK', 'BG'],
    'Östeuropa': ['RU', 'BY', 'UA', 'MD', 'RO'],
}
EUROPE_OF = {c: r for r, cs in EUROPE.items() for c in cs}
CONT_OVERRIDE = {'CY': 'Europe', 'MV': 'Asia', 'MU': 'Africa', 'SC': 'Africa', 'SH': 'Africa', 'IO': 'Asia', 'TF': 'Antarctica', 'HM': 'Antarctica', 'GS': 'South America'}

# Rättelser av svenska namn i Natural Earth
NAME_FIX = {'Tokyo prefektur': 'Tokyo', 'Bombay': 'Mumbai', 'Madras': 'Chennai', 'Calcutta': 'Kolkata', 'Washington, D.C.': 'Washington D.C.', 'Sankt Petersburg': 'Sankt Petersburg'}
COUNTRY_FIX = {'CZ': 'Tjeckien', 'MK': 'Nordmakedonien', 'SZ': 'Eswatini', 'CD': 'Kongo-Kinshasa', 'CG': 'Kongo-Brazzaville',
               'CI': 'Elfenbenskusten', 'MM': 'Myanmar', 'TL': 'Östtimor', 'VA': 'Vatikanstaten', 'BA': 'Bosnien och Hercegovina',
               'KR': 'Sydkorea', 'KP': 'Nordkorea', 'US': 'USA', 'GB': 'Storbritannien', 'AE': 'Förenade Arabemiraten'}
# Huvudstad där Natural Earth väljer annorlunda än svenska skolböcker
CAPITAL_FIX = {'BO': 'Sucre', 'NL': 'Amsterdam', 'CI': 'Yamoussoukro', 'MY': 'Kuala Lumpur', 'LK': 'Colombo', 'MM': 'Naypyidaw',
               'BJ': 'Porto-Novo', 'TZ': 'Dodoma', 'ZA': 'Pretoria', 'PS': 'Ramallah', 'IL': 'Jerusalem'}
# Huvudstädernas namn på originalspråk där källorna har engelsk form, och svenska namn som ändrats
LOCAL_CAPITAL = {'CZ': 'Praha', 'AD': 'Andorra la Vella', 'ME': 'Podgorica', 'LU': 'Lëtzebuerg', 'MT': 'Il-Belt Valletta'}
LOCAL_COUNTRY = {'ME': 'Crna Gora', 'LU': 'Lëtzebuerg'}
SV_CAPITAL = {'UA': 'Kyiv'}
CAPITAL_ALTS = {'UA': ['Kiev'], 'FI': ['Helsinki'], 'DK': ['Kobenhavn'], 'IT': ['Roma'], 'PT': ['Lisboa'],
                'CZ': ['Praha', 'Prague'], 'BE': ['Bruxelles', 'Brussel'], 'RO': ['Bucuresti'], 'AT': ['Vienna'],
                'GR': ['Athen', 'Athína'], 'PL': ['Warsawa', 'Warszawa'], 'MD': ['Chisinau', 'Kisjinjov'], 'BY': ['Minsk']}
CITY_ORDER = {'NL': ['Amsterdam', 'Rotterdam', 'Haag'], 'PL': ['Warszawa', 'Kraków', 'Łódź']}
CAPITAL_NOTE = {'LK': 'Den officiella huvudstaden är Sri Jayawardenepura Kotte, en förort till Colombo där regeringen sitter.',
                'MM': 'Naypyidaw har varit huvudstad sedan 2005. Tidigare var Rangoon (Yangon) huvudstad.',
                'NR': 'Nauru har ingen officiell huvudstad – regeringen sitter i Yaren.','UA': 'Kyiv är den ukrainska formen som Språkrådet rekommenderar. Kiev är den äldre svenska (ryska) formen.','BO': 'Sucre är konstitutionell huvudstad, regeringen sitter i La Paz.',
                'NL': 'Regeringen sitter i Haag.',
                'ZA': 'Sydafrika har tre huvudstäder: Pretoria (regering), Kapstaden (parlament) och Bloemfontein (domstolar).',
                'IL': 'Israel räknar Jerusalem som huvudstad, men de flesta länder har sina ambassader i Tel Aviv.',
                'CI': 'Abidjan är största stad och ekonomiskt centrum.', 'TZ': 'Dar es-Salaam är största stad.',
                'BJ': 'Regeringen sitter i Cotonou.', 'MY': 'Regeringen sitter i Putrajaya.'}

# --- CLDR: officiellt språk och valuta per land ---
ti = json.load(open(f'{SRC}/territoryInfo.json'))['supplemental']['territoryInfo']
cd = json.load(open(f'{SRC}/currencyData.json'))['supplemental']['currencyData']['region']

def main_language(iso):
    info = ti.get(iso, {}).get('languagePopulation', {})
    best = None
    for lang, v in info.items():
        status = v.get('_officialStatus', '')
        score = float(v.get('_populationPercent', 0)) + (100 if status in ('official', 'de_facto_official') else 0)
        if best is None or score > best[1]: best = (lang, score)
    return best[0].split('_')[0] if best else 'en'

def official_languages(iso):
    info = ti.get(iso, {}).get('languagePopulation', {})
    langs = [(l.split('_')[0], float(v.get('_populationPercent', 0))) for l, v in info.items()
             if v.get('_officialStatus', '') in ('official', 'de_facto_official', 'official_regional')]
    return [l for l, _ in sorted(langs, key=lambda x: -x[1])][:3]

def currency(iso):
    for entry in cd.get(iso, []):
        for code, v in entry.items():
            if '_to' not in v and v.get('_tender', 'true') != 'false': return code
    return ''

def endonym_country(iso, lang):
    try: return Locale(lang).territories.get(iso, '')
    except Exception: return ''

NE_LANGS = {'de', 'es', 'fr', 'pt', 'ru', 'zh', 'ar', 'bn', 'el', 'hi', 'hu', 'id', 'it', 'ja', 'ko', 'nl', 'pl', 'sv', 'tr', 'vi', 'fa', 'he', 'uk', 'ur'}
TZ_CITY = {}
def endonym_city(props, lang):
    return ' '.join(_endonym_city(props, lang).split())

def _endonym_city(props, lang):
    """Stadens namn på landets språk: CLDR (tidszonsstäder), sedan Natural Earth, sedan lokalt namn."""
    name_en = props.get('NAME_EN') or props.get('NAME')
    tz = props.get('TIMEZONE') or ''
    if tz:
        try:
            city = Locale(lang).time_zones.get(tz, {}).get('city')
            if city and tz.split('/')[-1].replace('_', ' ').lower() in (name_en or '').lower() + ' ' + (props.get('NAME') or '').lower():
                return city
        except Exception: pass
    if lang in NE_LANGS and props.get('NAME_' + lang.upper()): return props['NAME_' + lang.upper()]
    return props.get('NAME') or name_en

# --- Länder ---
countries = load('ne_50m_admin_0_countries')
c10 = {f['properties']['ADM0_A3']: f for f in load('ne_10m_admin_0_countries')}
recs = []
for f in countries:
    p = f['properties']
    iso = p['ISO_A2_EH'] if p['ISO_A2_EH'] not in ('-99', None) else p['ISO_A2']
    if iso in ('-99', None) or (p['TYPE'] == 'Indeterminate' and iso != 'PS') or p['CONTINENT'] == 'Antarctica' and iso != 'AQ': continue
    if iso == 'AQ': continue
    g = shape(f['geometry'])
    if g.is_empty: continue
    recs.append((iso, p, g))

def ring_area_km2(coords):
    # sfärisk polygonarea (km²)
    R = 6371.0088; s = 0.0
    for (x1, y1), (x2, y2) in zip(coords, coords[1:]):
        s += math.radians(x2 - x1) * (2 + math.sin(math.radians(y1)) + math.sin(math.radians(y2)))
    return abs(s * R * R / 2)

def area_km2(g):
    polys = [g] if isinstance(g, Polygon) else list(g.geoms)
    return sum(ring_area_km2(list(p.exterior.coords)) - sum(ring_area_km2(list(i.coords)) for i in p.interiors) for p in polys)

# Grannländer (landgränser) ur de detaljerade 10m-gränserna
geo10 = {}
for iso, p, g in recs:
    f10 = c10.get(p['ADM0_A3'])
    geo10[iso] = shape(f10['geometry']).buffer(0) if f10 else g.buffer(0)
neighbors = collections.defaultdict(set)
isos = list(geo10)
for i, a in enumerate(isos):
    ga = geo10[a]
    for b in isos[i + 1:]:
        gb = geo10[b]
        if ga.bounds[0] > gb.bounds[2] + 0.1 or gb.bounds[0] > ga.bounds[2] + 0.1 or ga.bounds[1] > gb.bounds[3] + 0.1 or gb.bounds[1] > ga.bounds[3] + 0.1: continue
        try:
            inter = ga.buffer(0.01).intersection(gb.buffer(0.01))
            if not inter.is_empty and inter.area > 1e-5:
                neighbors[a].add(b); neighbors[b].add(a)
        except Exception: pass

# --- Städer ---
places = [f['properties'] for f in load('ne_10m_populated_places')]
by_a3 = collections.defaultdict(list)
for pl in places: by_a3[pl['ADM0_A3']].append(pl)
by_iso2 = collections.defaultdict(list)
for pl in places:
    if pl.get('ISO_A2') and pl['ISO_A2'] != '-99': by_iso2[pl['ISO_A2']].append(pl)

def city_pop(pl):
    # FN:s siffror (POP2025/POP2020) för större städer, annars Natural Earths uppskattning
    # FN-siffrorna anges i tusental
    un = int(pl.get('POP2025') or 0) or int(pl.get('POP2020') or 0)
    return un * 1000 if un else int(pl.get('POP_MAX') or 0)

def city_rec(pl, lang):
    sv = NAME_FIX.get(pl.get('NAME_SV') or '', pl.get('NAME_SV') or pl.get('NAME_EN') or pl['NAME'])
    sv = ' '.join(sv.split())
    alts = sorted({x for x in (pl.get('NAME_EN'), pl.get('NAME'), pl.get('NAMEASCII')) if x and x != sv})
    return dict(sv=sv, local=endonym_city(pl, lang), alts=alts, lat=round(pl['LATITUDE'], 3), lon=round(pl['LONGITUDE'], 3), pop=city_pop(pl))

out = []
for iso, p, g in recs:
    lang = main_language(iso)
    cand = by_a3.get(p['ADM0_A3']) or by_iso2.get(iso, [])
    caps = [c for c in cand if c['FEATURECLA'] == 'Admin-0 capital']
    if iso in CAPITAL_FIX:
        want = CAPITAL_FIX[iso]
        pick = [c for c in cand if want.lower() in (c['NAME'] or '').lower() or want.lower() in (c.get('NAME_EN') or '').lower()]
        if pick: caps = pick
    caps.sort(key=lambda c: -(c.get('POP_MAX') or 0))
    capital = city_rec(caps[0], lang) if caps else None
    if iso == 'NR' and not capital:
        capital = dict(sv='Yaren', local='Yaren', alts=[], lat=-0.547, lon=166.921, pop=1100)
    if capital:
        if iso in LOCAL_CAPITAL: capital['local'] = LOCAL_CAPITAL[iso]
        if iso in SV_CAPITAL: capital['alts'] = sorted(set(capital['alts'] + [capital['sv']])); capital['sv'] = SV_CAPITAL[iso]
        capital['alts'] = sorted(set(capital['alts'] + CAPITAL_ALTS.get(iso, []) + [capital['local']]) - {capital['sv']})
    top = sorted(cand, key=lambda c: -city_pop(c))[:3]
    if iso in CITY_ORDER:
        named = [next((c for c in cand if (c.get('NAME_SV') or c['NAME']) == n), None) for n in CITY_ORDER[iso]]
        top = [c for c in named if c]
    cont = CONT_SV.get(CONT_OVERRIDE.get(iso, p['CONTINENT']), p['CONTINENT'])
    sub = EUROPE_OF.get(iso) if cont == 'Europa' else SUB_SV.get(p['SUBREGION'], p['SUBREGION'])
    if cont == 'Europa' and not sub: sub = 'Övriga Europa'
    SV_LOC = Locale('sv').territories
    sv = COUNTRY_FIX.get(iso) or SV_LOC.get(iso) or p['NAME_SV']
    out.append(dict(
        iso=iso, sv=sv, en=p['NAME_EN'], local=LOCAL_COUNTRY.get(iso) or endonym_country(iso, lang) or p['NAME'], lang=lang,
        langs=official_languages(iso) or [lang], cur=currency(iso), cont=cont, region=sub,
        sovereign=p['TYPE'] in ('Sovereign country', 'Country', 'Disputed', 'Sovereignty') and p['SOVEREIGNT'] == p['ADMIN'] or iso in ('XK', 'PS', 'TW', 'VA'),
        owner=p['SOVEREIGNT'] if p['SOVEREIGNT'] != p['ADMIN'] else '',
        pop=int(p['POP_EST'] or 0), popYear=int(p.get('POP_YEAR') or 0), area=int(round(area_km2(geo10[iso]))),
        lx=round(p['LABEL_X'], 3), ly=round(p['LABEL_Y'], 3), capital=capital, capitalNote=CAPITAL_NOTE.get(iso, ''),
        cities=[dict(city_rec(c, lang), sv=SV_CAPITAL.get(iso, city_rec(c, lang)['sv']) if capital and c is caps[0] else city_rec(c, lang)['sv']) for c in top],
        neighbors=sorted(neighbors[iso]),
    ))
out.sort(key=lambda c: c['sv'])

# --- Gränser: förenkla och skriv binärt ---
def rings(g, tol):
    polys = [g] if isinstance(g, Polygon) else list(g.geoms)
    res = []
    for poly in polys:
        s = poly.simplify(tol, preserve_topology=True)
        if s.is_empty: continue
        for pp in ([s] if isinstance(s, Polygon) else list(s.geoms)):
            ext = list(pp.exterior.coords)
            if len(ext) >= 4: res.append(ext)
    return res

geom = {iso: g for iso, p, g in recs}
with open(f'{OUT}/shapes.bin', 'wb') as fh:
    fh.write(struct.pack('<i', len(out)))
    total = 0
    for c in out:
        rs = rings(geom[c['iso']], 0.03)
        fh.write(struct.pack('<i', len(rs)))
        for r in rs:
            fh.write(struct.pack('<i', len(r))); total += len(r)
            for x, y in r: fh.write(struct.pack('<hh', int(round(x * 100)), int(round(y * 100))))
print('punkter i gränser:', total)

json.dump(out, open(f'{OUT}/countries.json', 'w'), ensure_ascii=False, separators=(',', ':'))

# --- Älvar, sjöar, berg ---
def lines(g, tol):
    gs = g.simplify(tol)
    parts = [gs] if isinstance(gs, LineString) else list(getattr(gs, 'geoms', []))
    return [[[round(x, 2), round(y, 2)] for x, y in l.coords] for l in parts if len(l.coords) >= 2]

rivers = collections.OrderedDict()
for f in load('ne_10m_rivers_lake_centerlines'):
    p = f['properties']
    if (p.get('scalerank') or 99) > 4 or p.get('featurecla') == 'Lake Centerline': continue
    name = p.get('name_sv') or p.get('name_en') or p.get('name')
    if not name or not f['geometry']: continue
    rivers.setdefault(name, []).extend(lines(shape(f['geometry']), 0.03))
lakes = []
for f in load('ne_50m_lakes'):
    p = f['properties']
    if (p.get('scalerank') or 99) > 3 or not f['geometry']: continue
    name = p.get('name_sv') or p.get('name')
    g = shape(f['geometry'])
    lakes.append(dict(name=name or '', rings=[[[round(x, 2), round(y, 2)] for x, y in r] for r in rings(g, 0.03)],
                      lx=round(g.representative_point().x, 2), ly=round(g.representative_point().y, 2)))
ranges = []
for f in load('ne_10m_geography_regions_polys'):
    p = f['properties']
    if p['FEATURECLA'] != 'Range/mtn' or (p.get('SCALERANK') or 99) > 3: continue
    g = shape(f['geometry'])
    ranges.append(dict(name=p.get('NAME_SV') or p['NAME'], rings=[[[round(x, 2), round(y, 2)] for x, y in r] for r in rings(g, 0.05)],
                       lx=round(g.representative_point().x, 2), ly=round(g.representative_point().y, 2)))
peaks = []
for f in load('ne_10m_geography_regions_elevation_points'):
    p = f['properties']
    if (p.get('scalerank') or 99) > 3 or not p.get('elevation'): continue
    x, y = f['geometry']['coordinates']
    nm = p.get('name_sv') or p.get('name')
    if not nm or int(p['elevation']) < 500 or 'pass' in nm.lower(): continue
    peaks.append(dict(name=nm, elev=int(p['elevation']), lon=round(x, 2), lat=round(y, 2)))
EXTRA_PEAKS = [('Kebnekaise', 2097, 18.53, 67.90), ('Galdhøpiggen', 2469, 8.31, 61.64), ('Matterhorn', 4478, 7.66, 45.98),
    ('Zugspitze', 2962, 10.98, 47.42), ('Etna', 3357, 14.99, 37.75), ('Vesuvius', 1281, 14.43, 40.82), ('Olympen', 2918, 22.36, 40.09),
    ('Mulhacén', 3479, -3.31, 37.05), ('Ben Nevis', 1345, -5.00, 56.80), ('Musala', 2925, 23.59, 42.18), ('Gerlach', 2655, 20.13, 49.16),
    ('Hekla', 1491, -19.67, 63.99), ('Fuji', 3776, 138.73, 35.36), ('Mount Kenya', 5199, 37.31, -0.15), ('Chimborazo', 6263, -78.82, -1.47),
    ('Aoraki', 3724, 170.14, -43.59), ('Halti', 1324, 21.28, 69.31), ('Triglav', 2864, 13.84, 46.38), ('Großglockner', 3798, 12.69, 47.07)]
have = {p['name'] for p in peaks}
peaks += [dict(name=n, elev=e, lon=x, lat=y) for n, e, x, y in EXTRA_PEAKS if n not in have]
for lk in lakes:
    lk['name'] = lk.get('name') or ''
feats = dict(rivers=[dict(name=k, lines=v) for k, v in rivers.items()], lakes=lakes, ranges=ranges, peaks=peaks)
json.dump(feats, open(f'{OUT}/features.json', 'w'), ensure_ascii=False, separators=(',', ':'))
print('länder', len(out), 'älvar', len(rivers), 'sjöar', len(lakes), 'bergskedjor', len(ranges), 'toppar', len(peaks))
