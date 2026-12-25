"""Takes the height of every road from the blocks of the world, in place of the map's.

The drawn map shows one height for a bridge that rises and falls, so a road over one ran under its deck. Each road
follows the surface that is continuous from end to end, has room to drive and looks like road; roads that meet
agree on the height of their junction. A road that no car gets through, for bollards or a wall, is marked closed. If any block it needs is missing from
the region folder, it says which files to look at and writes nothing.

usage: python3 -I heights.py <reveille-roads.json> <region folder> <out.json>
"""
import collections
import json
import os
import re
import sys
from multiprocessing import Pool

import numpy as np

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from anvil import blocks, chunks

LOW, HIGH = 48, 160
LEVELS = HIGH - LOW
AIR, SOLID, ROAD, TALL = 0, 1, 2, 3
ROADS = {'cyan_terracotta', 'gray_concrete_powder', 'mud', 'gray_wool', 'deepslate_tiles', 'deepslate_tile_slab',
         'cobbled_deepslate', 'cobbled_deepslate_slab', 'chiseled_deepslate', 'cracked_deepslate_tiles',
         'polished_deepslate', 'black_concrete_powder', 'deepslate_tile_stairs', 'cobbled_deepslate_stairs',
         'spruce_planks', 'rooted_dirt', 'podzol', 'dirt_path', 'coarse_dirt', 'gray_concrete', 'tuff',
         'smooth_quartz', 'smooth_quartz_slab', 'quartz_block', 'yellow_terracotta', 'red_terracotta',
         'white_concrete_powder', 'white_concrete', 'polished_diorite', 'diorite', 'light_gray_wool',
         'light_gray_concrete_powder'}
PASSED = re.compile(r'air$|water|lava|grass$|fern|flower|tulip|poppy|dandelion|orchid|allium|bluet|daisy|lily|rose|peony'
                    r'|lilac|sapling|torch|button|pressure_plate|sign$|banner|carpet|rail$|redstone_wire|tripwire|lever|vine'
                    r'|sugar_cane|^snow$|bush$|mushroom$|fungus|roots|sprouts|kelp|seagrass|^light$|string|cobweb|petals|litter|trapdoor')


def kind(name):
    name = name.split(':')[-1]
    if name.endswith(('_wall', '_fence', '_fence_gate')):
        return TALL
    return ROAD if name in ROADS else AIR if PASSED.search(name) and not name.endswith('_block') else SOLID


def read(job):
    path, rx, rz, wanted = job
    found = {}
    if not os.path.exists(path):
        return found
    for i, chunk in chunks(path):
        at = (rx * 32 + i % 32, rz * 32 + i // 32)
        # One that cannot be read, or was never finished, is left out: need() says so.
        if at not in wanted or isinstance(chunk, tuple) or not chunk.get('sections'):
            continue
        levels = np.zeros((LEVELS, 16, 16), np.uint8)
        for section in chunk.get('sections', []):
            y = section.get('Y', -99) * 16 - LOW
            if not 0 <= y < LEVELS:
                continue
            got = blocks(section)
            if got is None:
                continue
            kinds = np.array([kind(n) for n in got[0]], np.uint8)
            levels[y:y + 16] = kinds[0] if got[1] is None else kinds[got[1]].reshape(16, 16, 16)
        found[at] = levels
    return found


def reach(e):
    """How far from the middle of a road its blocks are looked at."""
    return max(3, (e.get('width') or 6) / 2) + 2


def under(e, line):
    """The chunks with blocks that are looked at for a road."""
    side = int(np.ceil(reach(e)))
    # No further apart than a chunk is wide, so that none between two is missed.
    steps = sorted({*range(-side, side, 15), side})
    return {(int(np.floor(x + dx)) >> 4, int(np.floor(z + dz)) >> 4)
            for x, z in zip(line[2], line[4]) for dx in steps for dz in steps}


def world(folder, wanted):
    regions = collections.defaultdict(set)
    for x, z in wanted:
        regions[x >> 5, z >> 5].add((x, z))
    found = {}
    with Pool() as pool:
        for part in pool.imap_unordered(read, [(f'{folder}/r.{x}.{z}.mca', x, z, c) for (x, z), c in regions.items()]):
            found.update(part)
    return found


def need(found, under_roads, folder):
    """Stops when blocks of a road were not read: they would count as empty, and the road as closed."""
    missing = set().union(*under_roads.values()) - set(found)
    if missing:
        files = sorted({f'r.{x >> 5}.{z >> 5}.mca' for x, z in missing})
        roads = sum(not missing.isdisjoint(chunks) for chunks in under_roads.values())
        sys.exit(f'{len(missing)} chunks under {roads} of {len(under_roads)} roads are not in {folder}, or cannot be '
                 f'read. Nothing was written. Look at: {", ".join(files[:10])}'
                 + (f' and {len(files) - 10} more' if len(files) > 10 else ''))


def sample(points):
    """A point a block: x, y, z and the direction to the right."""
    p = np.array(points, float)
    along = np.r_[0, np.cumsum(np.hypot(np.diff(p[:, 0]), np.diff(p[:, 2])))]
    s = np.linspace(0, along[-1], max(2, int(round(along[-1])) + 1))
    x, y, z = (np.interp(s, along, p[:, i]) for i in range(3))
    dx, dz = np.gradient(x), np.gradient(z)
    n = np.maximum(np.hypot(dx, dz), 1e-9)
    return s, along, x, y, z, -dz / n, dx / n


def costs(chunk, x, y, z, rx, rz):
    """What each level costs as the top road block at each point: little where a car can stand on road."""
    total = np.zeros((len(x), LEVELS), np.float32)
    for side in (-2, -1, 0, 1, 2):
        for i, (px, pz) in enumerate(zip(x + rx * side, z + rz * side)):
            bx, bz = int(np.floor(px)), int(np.floor(pz))
            levels = chunk.get((bx >> 4, bz >> 4))
            if levels is None:
                total[i] += 1
                continue
            column = levels[:, bz & 15, bx & 15]
            free = np.ones(LEVELS, bool)
            free[:-2] = (column[1:-1] == AIR) & (column[2:] == AIR)
            total[i] += np.where((column > 0) & (column != TALL) & free, np.where(column == ROAD, 0, .4), 1)
    return total / 5 + .02 * np.abs(np.arange(LEVELS)[None] + LOW - np.asarray(y)[:, None])


GAP = np.abs(np.arange(LEVELS)[:, None] - np.arange(LEVELS)[None])
MOVE = np.where(GAP <= 1, .05 * GAP, 3 + .5 * GAP).astype(np.float32)


def walk(cost, start):
    total = start
    back = np.zeros(cost.shape, np.int16)
    for i in range(1, len(cost)):
        through = total[:, None] + MOVE
        back[i] = through.argmin(0)
        total = through.min(0) + cost[i]
    return total, back


def simplify(s, y, keep, most=.6):
    """The points a straight line between which stays within that of every height."""
    chosen = sorted(keep)
    out = [chosen[0]]
    for a, b in zip(chosen, chosen[1:]):
        stack, between = [(a, b)], []
        while stack:
            i, j = stack.pop()
            if j - i < 2:
                continue
            off = np.abs(y[i:j + 1] - np.interp(s[i:j + 1], [s[i], s[j]], [y[i], y[j]]))
            k = int(off.argmax())
            if off[k] > most:
                between.append(i + k)
                stack += [(i, i + k), (i + k, j)]
        out += sorted(between) + [b]
    return out


# Drawn through a garden pavilion at 4120, 1135: there is a way round it, but not one to drive. 930, a paved square,
# meets roads 62 and 931 at 3775, 3854 across a kerb with a fence along it. 423, 1326 and 44 cross a square at
# 3662..3702, 500, with iron bars and walls across both ends and bollards on pistons. 984 and 1147 are an arcade at
# 4233, 1007..1055, under a roof and 3 wide between its pillars. 216 meets 641 and 1074 at 3558, 5366 from ground a
# block higher, across a wall, leaving 463 joined only to closed roads. 1015 meets 150 and 604 at 3118, 3756 across a
# verge of trees and kerbs. 165 meets 164 at 3467, 3868 through a gap of 2 blocks in a verge of trees. 1230 ran
# back along one-way 1229 at 2423, 3209 into a junction it could not leave. 1161 runs through a timber stall at
# 1297, 2672..2691, with room for one car between it and the trees.
NOT_ROADS = {186, 1350, 1351, 930, 423, 1326, 44, 984, 1147, 216, 463, 1015, 165, 1230, 1161}


def is_open(chunk, e):
    """Whether a car, three blocks wide, gets from one end of the road to the other on or close beside it."""
    columns = {}

    def column(x, z):
        if (x, z) not in columns:
            levels = chunk.get((x >> 4, z >> 4))
            columns[x, z] = np.zeros(LEVELS, np.uint8) if levels is None else levels[:, z & 15, x & 15].tolist()
        return columns[x, z]

    def stands(x, z, f):
        middle = column(x, z)
        if not 1 <= f < LEVELS - 2 or not middle[f - 1] or middle[f] or middle[f + 1]:
            return False
        return all(c[f] != TALL and not c[f + 1] for c in (column(x + i, z + j) for i in (-1, 0, 1) for j in (-1, 0, 1)))

    _, _, x, y, z, *_ = sample(e['points'])
    side = reach(e)
    near = set()
    for px, pz in zip(x, z):
        for i in range(int(np.floor(px - side)), int(np.ceil(px + side)) + 1):
            for j in range(int(np.floor(pz - side)), int(np.ceil(pz + side)) + 1):
                if np.hypot(i + .5 - px, j + .5 - pz) <= side:
                    near.add((i, j))
    ends = [(x[0], z[0], y[0]), (x[-1], z[-1], y[-1])]
    close = min(side, len(x) / 3)
    queue = collections.deque()
    for i, j in near:
        if np.hypot(i + .5 - ends[0][0], j + .5 - ends[0][1]) <= close:
            for f in range(int(ends[0][2]) - LOW - 1, int(ends[0][2]) - LOW + 4):
                if stands(i, j, f):
                    queue.append((i, j, f))
    seen = set(queue)
    while queue:
        i, j, f = queue.popleft()
        if np.hypot(i + .5 - ends[1][0], j + .5 - ends[1][1]) <= close and abs(f + LOW - 1 - ends[1][2]) <= 3:
            return True
        for a, b in ((i + 1, j), (i - 1, j), (i, j + 1), (i, j - 1)):
            if (a, b) in near:
                for g in (f, f + 1, f - 1):
                    if (a, b, g) not in seen and stands(a, b, g):
                        seen.add((a, b, g))
                        queue.append((a, b, g))
                        break
    return False


def main(source, folder, target):
    with open(source) as f:
        data = json.load(f)
    roads = [e for e in data['edges'] if e['kind'] in ('road', 'highway')]
    lines = {e['id']: sample(e['points']) for e in roads}
    under_roads = {e['id']: under(e, lines[e['id']]) for e in roads}
    chunk = world(folder, set().union(*under_roads.values()))
    need(chunk, under_roads, folder)
    cost = {i: costs(chunk, *l[2:]) for i, l in lines.items()}
    at = {n['id']: n for n in data['nodes']}
    meets = collections.defaultdict(list)
    for e in roads:
        meets[e['from']].append((e['id'], False, e['to']))
        meets[e['to']].append((e['id'], True, e['from']))
    level = {n: int(np.clip(round(at[n]['y']) - LOW, 0, LEVELS - 1)) for n in meets}
    for turn in range(6):
        changed = 0
        for n, ends in meets.items():
            total = .02 * np.abs(np.arange(LEVELS) + LOW - at[n]['y'])
            for road, backwards, other in ends:
                c = cost[road] if backwards is False else cost[road][::-1]
                start = np.full(LEVELS, 1e6, np.float32)
                if other == n:
                    continue
                start[level[other]] = 0
                total = total + walk(c[::-1], start)[0]
            best = int(total.argmin())
            changed += best != level[n]
            level[n] = best
        print('pass', turn, 'junctions moved', changed, flush=True)
        if not changed:
            break
    moved = collections.Counter()
    for e in roads:
        s, along, x, y, z, *_ = lines[e['id']]
        start = np.full(LEVELS, 1e6, np.float32)
        start[level[e['from']]] = 0
        back = walk(cost[e['id']], start)[1]
        found = np.zeros(len(s), int)
        found[-1] = level[e['to']]
        for i in range(len(s) - 1, 0, -1):
            found[i - 1] = back[i][found[i]]
        found = found + LOW
        corners = {int(np.abs(s - a).argmin()): p for a, p in zip(along, e['points'])}
        points = []
        for i in simplify(s, found, set(corners) | {0, len(s) - 1}):
            p = corners.get(i)
            points.append([p[0] if p else round(float(x[i]), 1), float(found[i]), p[2] if p else round(float(z[i]), 1)])
        e['points'] = points
        off = np.abs(found - y)
        moved['over 2'] += int((off > 2).sum())
        moved['all'] += len(s)
        if (off > 2).sum() > 25:
            print('road', e['id'], 'more than 2 off for', int((off > 2).sum()), 'of', len(s), 'worst', int(off.max()))
    for n in meets:
        at[n]['y'] = float(level[n] + LOW)
    print(dict(moved))
    closed = []
    for e in roads:
        e['closed'] = e['id'] in NOT_ROADS or not is_open(chunk, e)
        if e['closed']:
            closed.append(e['id'])
    print(len(closed), 'closed to cars,', sum(int(lines[i][0][-1]) for i in closed), 'blocks:', closed)
    with open(target, 'w') as f:
        json.dump(data, f)


if __name__ == '__main__':
    main(*sys.argv[1:4])
