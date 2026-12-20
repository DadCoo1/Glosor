"""Bygger delområden: svenska landskap och län, Europas hav och vikar, USA:s delstater och Kanadas provinser.
Källor: Natural Earth (public domain), perliedman/svenska-landskap (CC0, Lantmäteriets distriktskarta).
Utdata: assets/geo/subs.json + subshapes.bin (samma format som shapes.bin, en block per uppsättning)."""
import json, struct, sys, math
from shapely.geometry import shape, Point, box, MultiPolygon, Polygon
from shapely.ops import polylabel

SRC = '/tmp/geo_src'
OUT = sys.argv[1]
LANDSKAP = '/home/claude/perliedman/svenska-landskap/svenska-landskap-klippt.geo.json'

places = [f['properties'] | {'_pt': Point(f['geometry']['coordinates'])} for f in json.load(open(f'{SRC}/ne_10m_populated_places.geojson'))['features']]
def ppop(p):
    un = int(p.get('POP2025') or 0) or int(p.get('POP2020') or 0)
    return un * 1000 if un else int(p.get('POP_MAX') or 0)
def pname(p):
    return p.get('NAME_SV') or p['NAME']

def area_km2(g):
    # Ytan i km² (enkel projektion runt geometrins latitud)
    lat = g.centroid.y
    return int(g.area * 111.32 ** 2 * math.cos(math.radians(lat)))

def label(g):
    big = max(g.geoms, key=lambda x: x.area) if isinstance(g, MultiPolygon) else g
    try:
        p = polylabel(big, tolerance=0.02)
    except Exception:
        p = big.representative_point()
    return round(p.x, 3), round(p.y, 3)

def rings(g, tol, min_area):
    g = g.simplify(tol, preserve_topology=True)
    polys = list(g.geoms) if isinstance(g, MultiPolygon) else [g]
    out = []
    biggest = max(p.area for p in polys) if polys else 0
    for p in polys:
        if p.is_empty or (p.area < min_area and p.area < biggest):
            continue
        out.append([(round(x, 2), round(y, 2)) for x, y in p.exterior.coords])
    return out

ALL_GEOMS = {}
GN = json.load(open('/tmp/factsrc/gnc/geonamescache/data/cities15000.json'))
GN_ISO = {'USA': 'US', 'CAN': 'CA', 'SWE': 'SE'}
GN_PTS = {}
for v in GN.values():
    if v['countrycode'] in ('US', 'CA'):
        GN_PTS.setdefault(v['countrycode'], []).append((v, Point(v['longitude'], v['latitude'])))
# Sverige: även mindre orter (minst 1 000 invånare) så att små landskap också får städer
for v in json.load(open('/tmp/factsrc/gnc/geonamescache/data/cities1000.json')).values():
    if v['countrycode'] == 'SE':
        GN_PTS.setdefault('SE', []).append((v, Point(v['longitude'], v['latitude'])))
# SCB:s tätorter 2025 (folkmängd). Övriga svenska orter visas utan siffra.
TATORT = {'Stockholm': 1674720, 'Göteborg': 684932, 'Malmö': 344906, 'Uppsala': 181881, 'Västerås': 133044,
          'Örebro': 130133, 'Linköping': 117605, 'Helsingborg': 117296, 'Lund': 100600}
SV_NAME = {'Gothenburg': 'Göteborg', 'New York City': 'New York'}
# Stadsdelar och statistiska områden som GeoNames listar som egna orter
NOT_CITY = {'Queens', 'The Bronx', 'Brooklyn', 'Manhattan', 'Staten Island', 'East Honolulu', 'Meads',
            'New South Memphis', 'Tri-Cities', 'East Los Angeles', 'Paradise', 'Spring Valley', 'Sunrise Manor',
            'Jamaica', 'Makakilo / Kapolei / Honokai Hale', 'Södermalm', 'Björlanda', 'Kungsholmen', 'Vasastan',
            'Östermalm', 'Hägersten', 'Södra Sandby', 'Bromma', 'Farsta', 'Skärholmen', 'Spånga', 'Kista', 'Rinkeby', 'Hässelby'}

def _km(a, b):
    return math.hypot((a.x - b.x) * 111 * math.cos(math.radians(a.y)), (a.y - b.y) * 111)

def cities_in(g, adm0, n=3, exclude=(), group=None, admin1=None):
    # En stad räknas till det område den ligger i, eller närmast (kuststäder utanför den klippta kusten)
    others = ALL_GEOMS.get(group, [])
    def mine(pt):
        d = g.distance(pt)
        return d < 0.12 and all(d <= o.distance(pt) for o in others if o is not g)
    # GeoNames (stad); stadsdelar inom 12 km från en större stad räknas inte
    pts = sorted([(v, pt) for v, pt in GN_PTS.get(GN_ISO[adm0], []) if v['name'] not in NOT_CITY and (v['admin1code'] == admin1 if admin1 else mine(pt))], key=lambda x: -x[0]['population'])
    keep = []
    for v, pt in pts:
        if any(_km(pt, kp) < 12 for _, kp in keep):
            continue
        keep.append((v, pt))
        if len(keep) == n:
            break
    out = []
    for v, pt in keep:
        name = SV_NAME.get(v['name'], v['name'])
        pop = TATORT.get(name, 0) if adm0 == 'SWE' else v['population']
        out.append(dict(sv=name, local='', lat=round(pt.y, 3), lon=round(pt.x, 3), pop=pop))
    return out

def city(name, adm0):
    cs = [p for p in places if p['ADM0_A3'] == adm0 and (pname(p) == name or p['NAME'] == name or p.get('NAMEASCII') == name)]
    if not cs:
        raise SystemExit(f'hittar inte {name} {adm0}')
    p = max(cs, key=ppop)
    iso2 = GN_ISO.get(adm0)
    gp = max([v for v, _ in GN_PTS.get(iso2, []) if v['name'] == name or name in v.get('alternatenames', [])],
             key=lambda v: v['population'], default=None)
    pop = TATORT.get(name, 0) if adm0 == 'SWE' else (gp['population'] if gp else 0)
    return dict(sv=name, local=p['NAME'] if p['NAME'] != name else '', lat=round(p['_pt'].y, 3), lon=round(p['_pt'].x, 3), pop=pop)

def neighbors(units, geoms):
    for i, a in enumerate(geoms):
        ab = a.buffer(0.03)
        units[i]['neighbors'] = [units[j]['id'] for j, b in enumerate(geoms) if j != i and ab.intersects(b)]

sets = []

# --- Svenska landskap ---
lf = json.load(open(LANDSKAP))['features']
ALL_GEOMS['ls'] = [shape(f['geometry']).buffer(0) for f in sorted(lf, key=lambda f: f['properties']['landskapskod'])]
units, geoms = [], []
for f in sorted(lf, key=lambda f: f['properties']['landskapskod']):
    p = f['properties']; g = ALL_GEOMS['ls'][len(units)]
    units.append(dict(id='LS-%02d' % p['landskapskod'], sv=p['landskap'], region=p['landsdel'], area=area_km2(g),
                      lx=label(g)[0], ly=label(g)[1], cities=cities_in(g, 'SWE', group='ls'), rings=rings(g, 0.008, 0.0005)))
    geoms.append(g)
neighbors(units, geoms)
sets.append(dict(key='se-landskap', title='Sveriges landskap', short='Landskap', icon='🇸🇪', unit='landskap',
                 capitalLabel='', lang='sv', iso='SE', lon=16.5, lat=62.5, span=17, regions=['Götaland', 'Svealand', 'Norrland'], units=units))

adm1 = [f for f in json.load(open(f'{SRC}/ne_10m_admin_1_states_provinces.geojson'))['features']]

# --- Svenska län ---
RES = {'Stockholm': 'Stockholm', 'Uppsala': 'Uppsala', 'Södermanland': 'Nyköping', 'Östergötland': 'Linköping', 'Jönköping': 'Jönköping',
       'Kronoberg': 'Växjö', 'Kalmar': 'Kalmar', 'Gotland': 'Visby', 'Blekinge': 'Karlskrona', 'Skåne': 'Malmö', 'Halland': 'Halmstad',
       'Västra Götaland': 'Göteborg', 'Värmland': 'Karlstad', 'Orebro': 'Örebro', 'Västmanland': 'Västerås', 'Dalarna': 'Falun',
       'Gävleborg': 'Gävle', 'Västernorrland': 'Härnösand', 'Jämtland': 'Östersund', 'Västerbotten': 'Umeå', 'Norrbotten': 'Luleå'}
LANDSDEL = {**{k: 'Götaland' for k in ['Skåne', 'Blekinge', 'Kronoberg', 'Kalmar', 'Jönköping', 'Östergötland', 'Gotland', 'Halland', 'Västra Götaland']},
            **{k: 'Svealand' for k in ['Stockholm', 'Uppsala', 'Södermanland', 'Västmanland', 'Orebro', 'Värmland', 'Dalarna']},
            **{k: 'Norrland' for k in ['Gävleborg', 'Västernorrland', 'Jämtland', 'Västerbotten', 'Norrbotten']}}
units, geoms = [], []
lan = sorted([f for f in adm1 if f['properties']['iso_a2'] == 'SE'], key=lambda f: f['properties']['name_sv'])
ALL_GEOMS['lan'] = [shape(f['geometry']).buffer(0) for f in lan]
for f in lan:
    p = f['properties']; g = ALL_GEOMS['lan'][len(units)]
    cap = city(RES[p['name']], 'SWE')
    units.append(dict(id='SE-' + p['postal'], sv=p['name_sv'], region=LANDSDEL[p['name']], area=area_km2(g),
                      lx=label(g)[0], ly=label(g)[1], capital=cap, cities=cities_in(g, 'SWE', group='lan'), rings=rings(g, 0.008, 0.0005)))
    geoms.append(g)
neighbors(units, geoms)
sets.append(dict(key='se-lan', title='Sveriges län', short='Län', icon='🇸🇪', unit='län', capitalLabel='Residensstad',
                 lang='sv', iso='SE', lon=16.5, lat=62.5, span=17, regions=['Götaland', 'Svealand', 'Norrland'], units=units))

# --- USA och Kanada ---
CAPS = {(p['properties']['ADM0_A3'], p['properties']['ADM1NAME']): p for p in
        [{'properties': x} for x in [q for q in places if q['FEATURECLA'] == 'Admin-1 capital']]}
CAP_FIX = {('USA', 'Minnesota'): 'Saint Paul', ('CAN', 'Ontario'): 'Toronto', ('USA', 'District of Columbia'): 'Washington'}
US_REG = {'Northeast': 'Nordöstra USA', 'Midwest': 'Mellanvästern', 'South': 'Södra USA', 'West': 'Västra USA'}
CA_REG = {'Western Canada': 'Västra Kanada', 'Eastern Canada': 'Östra Kanada', 'Northern Canada': 'Norra Kanada'}
for cc, adm0, key, title, short, icon, unit, regmap, lon, lat, span, tol in [
        ('US', 'USA', 'us-states', 'USA:s delstater', 'USA', '🇺🇸', 'delstat', US_REG, -98, 39, 62, 0.02),
        ('CA', 'CAN', 'ca-provinces', 'Kanadas provinser och territorier', 'Kanada', '🇨🇦', 'provins', CA_REG, -96, 60, 80, 0.03)]:
    units, geoms = [], []
    fs = [f for f in sorted([f for f in adm1 if f['properties']['iso_a2'] == cc], key=lambda f: f['properties']['name_sv']) if f['properties']['postal'] != 'DC']
    ALL_GEOMS[cc] = [shape(f['geometry']).buffer(0) for f in fs]
    for f in fs:
        p = f['properties']
        g = ALL_GEOMS[cc][len(units)]
        cp = CAPS.get((adm0, p['name']))
        capname = CAP_FIX.get((adm0, p['name'])) or (cp and pname(cp['properties']))
        if not capname:
            raise SystemExit(f'ingen huvudstad för {p["name"]}')
        capname = capname.replace('St.  Paul', 'Saint Paul')
        cap = city(capname, adm0)
        local = p['name'] if p['name'] != p['name_sv'] else ''
        units.append(dict(id=f'{cc}-' + p['postal'], sv=p['name_sv'], local=local, abbr=p['postal'], region=regmap.get(p['region'], ''),
                          area=int(p.get('area_sqkm') or 0) or area_km2(g), lx=label(g)[0], ly=label(g)[1], capital=cap,
                          cities=cities_in(g, adm0, group=cc, admin1=p['postal'] if cc == 'US' else None), rings=rings(g, tol, 0.02)))
        geoms.append(g)
    neighbors(units, geoms)
    regions = [r for r in regmap.values() if any(u['region'] == r for u in units)]
    sets.append(dict(key=key, title=title, short=short, icon=icon, unit=unit, capitalLabel='Huvudstad', lang='en', iso=cc,
                     lon=lon, lat=lat, span=span, regions=regions, units=units))

# --- Europas hav och vikar ---
SKIP = {'Inner Seas', 'Gulf of Gabès', 'Gulf of Sidra', 'Kangertittivaq', 'Storfjorden', 'Denmark Strait', 'Greenland Sea', 'North Atlantic Ocean'}
SEA_FIX = {'Strait of Gibraltar': 'Gibraltar sund', 'Sea of Azov': 'Azovska sjön'}
SUND = {'Dardanelles', 'Bosporus', 'Strait of Gibraltar', 'Øresund', 'Kattegat'}
KIND = {'sea': 'Hav', 'gulf': 'Vik', 'bay': 'Vik', 'strait': 'Sund', 'sound': 'Sund', 'channel': 'Kanal', 'fjord': 'Fjord', 'ocean': 'Ocean'}
clip = box(-32, 28, 62, 82)
units, geoms = [], []
for f in json.load(open(f'{SRC}/ne_10m_geography_marine_polys.geojson'))['features']:
    p = f['properties']
    if p['featurecla'] not in KIND or p['name'] in SKIP:
        continue
    g = shape(f['geometry']).buffer(0)
    c = g.representative_point()
    if not (-32 < c.x < 50 and 30 < c.y < 82):
        continue
    g = g.intersection(clip)
    if g.is_empty:
        continue
    kind = 'Sund' if p['name'] in SUND else KIND[p['featurecla']]
    if p['name'] == 'Kattegat':
        kind = 'Sund'
    if p['name'] == 'Skagerrak':
        kind = 'Hav'
    sv = SEA_FIX.get(p['name'], p.get('name_sv') or p['name'])
    units.append(dict(id='SEA-' + ''.join(ch for ch in p['name'] if ch.isalnum()), sv=sv, local=p['name'], region=kind, area=area_km2(g),
                      lx=label(g)[0], ly=label(g)[1], cities=[], rings=rings(g, 0.02, 0.01)))
    geoms.append(g)
neighbors(units, geoms)
units.sort(key=lambda u: u['sv'])
sets.append(dict(key='eu-seas', title='Europas hav och vikar', short='Hav och vikar', icon='🌊', unit='hav', capitalLabel='',
                 lang='en', iso='GB', lon=12, lat=55, span=58, regions=[], units=units, water=True))

# --- Skriv ---
buf = bytearray(struct.pack('<i', len(sets)))
npts = 0
for s in sets:
    buf += struct.pack('<i', len(s['units']))
    for u in s['units']:
        rs = u.pop('rings')
        buf += struct.pack('<i', len(rs))
        for r in rs:
            buf += struct.pack('<i', len(r)); npts += len(r)
            for x, y in r:
                buf += struct.pack('<hh', int(round(x * 100)), int(round(y * 100)))
open(f'{OUT}/subshapes.bin', 'wb').write(buf)
json.dump(sets, open(f'{OUT}/subs.json', 'w'), ensure_ascii=False, separators=(',', ':'))
for s in sets:
    print(s['key'], len(s['units']), [u['sv'] for u in s['units']][:60])
print('punkter', npts, 'bytes', len(buf))
