#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""把 FlyWire v783 全脑连接组压成移动端可运行的二进制连接包。

数据来源（均公开）：
  philshiu/Drosophila_brain_model  Connectivity_783.parquet / Completeness_783.csv
  HF: SLOP011/flywire-fafb-connectome  nodes.parquet（FlyWire 注释）
模型参数来源：Shiu et al. 2024, Nature（model.py default_params）
"""
import json, struct, sys, os
import numpy as np
import pandas as pd
import pyarrow.parquet as pq

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
DATA = os.path.join(ROOT, 'data', 'Drosophila_brain_model-main')
# 下载方式见 README「数据从哪里来」
NODES = os.path.join(ROOT, 'data', 'nodes.parquet')
OUT = os.path.join(ROOT, 'out')
if not os.path.isdir(OUT): os.makedirs(OUT)
FLOOR = int(sys.argv[1]) if len(sys.argv) > 1 else 5

# ---------- 分组规则 ----------
G = dict(OTHER=0, SUGAR=1, BITTER=2, SALT=3, GRN_OTHER=4, ORN=5, PHOTO=6,
         LOOM=7, MECH=8, HYGRO=9, THERMO=10, DN_ESCAPE=11, DN_BACK=12,
         DN_WALK=13, DN_FEED=14, DN_OTHER=15, ASCENDING=16, CENTRAL=17,
         OPTIC=18, MOTOR=19, KC=20, MBON=21, DAN=22, CX=23)
GROUP_NAMES = {v: k for k, v in G.items()}


def load_nodes():
    n = pd.read_parquet(NODES)
    n = n.drop_duplicates('root_id').set_index('root_id')
    comp = pd.read_csv(os.path.join(DATA, 'Completeness_783.csv'), index_col=0)
    # 以官方完整性列表为神经元顺序基准（与 model.py 一致）
    n = n.reindex(comp.index)
    n.index.name = 'root_id'
    return n


def classify(n):
    idx = n.index.to_numpy()
    N = len(n)
    g = np.zeros(N, dtype=np.int16)
    ct = n['cell_type'].fillna('').to_numpy()
    hb = n['hemibrain_type'].fillna('').to_numpy()
    sc = n['super_class'].fillna('').to_numpy()
    cc = n['cell_class'].fillna('').to_numpy()
    cs = n['cell_sub_class'].fillna('').to_numpy()

    def setg(mask, val):
        g[mask] = val

    # 视觉：先按大类铺底，再用特化类型覆盖（顺序不能反）
    setg((sc == 'optic') | (sc == 'visual_projection'), G['OPTIC'])
    loom = np.array(['LPLC2' in h or 'LC4' in h or 'LLPC2' in c for h, c in zip(hb, ct)])
    setg(loom, G['LOOM'])
    photo = (cc == 'visual') & np.array([c.startswith(('R1', 'R7', 'R8', 'R9')) or c.startswith('PR') for c in ct])
    setg(photo & ~loom, G['PHOTO'])

    setg((cc == 'gustatory') & (cs == 'sugar/water'), G['SUGAR'])
    setg((cc == 'gustatory') & (cs == 'bitter'), G['BITTER'])
    setg((cc == 'gustatory') & (cs == 'low-salt'), G['SALT'])
    setg((cc == 'gustatory') & ~np.isin(cs, ['sugar/water', 'bitter', 'low-salt']), G['GRN_OTHER'])
    setg(cc == 'olfactory', G['ORN'])
    setg(cc == 'hygrosensory', G['HYGRO'])
    setg(cc == 'thermosensory', G['THERMO'])
    setg((cc == 'mechanosensory') & (g == 0), G['MECH'])
    setg((sc == 'sensory') & (g == 0), G['GRN_OTHER'])

    # 下行神经元
    dn = sc == 'descending'
    setg(dn & np.isin(ct, ['DNp01']), G['DN_ESCAPE'])
    setg(dn & np.isin(ct, ['DNp09']), G['DN_BACK'])
    setg(dn & (g == 0) & np.array([c.startswith('DNa') for c in ct]), G['DN_WALK'])
    setg(dn & (g == 0) & np.array([c.startswith('DNg') for c in ct]), G['DN_FEED'])
    setg(dn & (g == 0), G['DN_OTHER'])

    setg(sc == 'ascending', G['ASCENDING'])
    setg(sc == 'motor', G['MOTOR'])
    setg(np.array([c in ('KCab', 'KCg-m', 'KCg-d', 'KCab-s', 'KCab-m', 'KCab-c', 'KCab-p', 'KCg-t')
                   or c.startswith('KC') for c in ct]) & (g == 0), G['KC'])
    setg(np.array([c.startswith('MBON') for c in ct]) & (g == 0), G['MBON'])
    setg(np.array([c.startswith(('PAM', 'PPL', 'DAN')) for c in ct]) & (g == 0), G['DAN'])
    setg((cc == 'CX') & (g == 0), G['CX'])
    setg((sc == 'central') & (g == 0), G['CENTRAL'])
    return g


def load_edges(idx_to_i, floor):
    """流式读连接表，做 floor 过滤，返回 (pre_i, post_i, syn_signed)"""
    pf = pq.ParquetFile(os.path.join(DATA, 'Connectivity_783.parquet'))
    pres, posts, ws = [], [], []
    for b in pf.iter_batches(batch_size=2_000_000,
                             columns=['Presynaptic_ID', 'Postsynaptic_ID',
                                      'Connectivity', 'Excitatory']):
        pre = b.column('Presynaptic_ID').to_numpy()
        post = b.column('Postsynaptic_ID').to_numpy()
        con = b.column('Connectivity').to_numpy()
        exc = b.column('Excitatory').to_numpy()
        m = con >= floor
        pre, post, con, exc = pre[m], post[m], con[m], exc[m]
        pi = idx_to_i.reindex(pre).to_numpy()
        qi = idx_to_i.reindex(post).to_numpy()
        ok = ~(np.isnan(pi) | np.isnan(qi))
        pres.append(pi[ok].astype(np.int32))
        posts.append(qi[ok].astype(np.int32))
        ws.append((con[ok] * np.where(exc[ok] > 0, 1, -1)).astype(np.int32))
    return (np.concatenate(pres), np.concatenate(posts), np.concatenate(ws))


def layout(n, g):
    """示意性三维布局：按脑区把神经元放在椭球内（FlyWire 无坐标随包发布）"""
    N = len(n)
    pos = np.zeros((N, 3), dtype=np.float32)
    rng = np.random.default_rng(7)
    # 每个大区给一个中心 + 半径
    region = {
        G['OPTIC']:        (-0.55, 0.0, 0.0, 0.42),
        G['LOOM']:         (-0.45, 0.0, -0.05, 0.18),
        G['PHOTO']:        (-0.85, 0.0, 0.0, 0.2),
        G['SUGAR']:        (0.0, -0.62, -0.3, 0.09),
        G['BITTER']:       (0.0, -0.62, -0.3, 0.09),
        G['SALT']:         (0.0, -0.62, -0.3, 0.09),
        G['GRN_OTHER']:    (0.0, -0.6, -0.3, 0.1),
        G['ORN']:          (0.0, -0.75, 0.1, 0.1),
        G['MECH']:         (0.15, -0.6, 0.05, 0.18),
        G['HYGRO']:        (0.1, -0.68, 0.0, 0.08),
        G['THERMO']:       (0.1, -0.68, 0.0, 0.08),
        G['KC']:           (0.12, 0.06, 0.18, 0.26),
        G['MBON']:         (0.12, 0.06, -0.06, 0.16),
        G['DAN']:          (0.12, 0.06, 0.06, 0.2),
        G['CX']:           (0.42, 0.0, 0.0, 0.16),
        G['DN_ESCAPE']:    (0.3, 0.3, -0.35, 0.1),
        G['DN_BACK']:      (0.3, 0.3, -0.3, 0.1),
        G['DN_WALK']:      (0.3, 0.3, -0.3, 0.1),
        G['DN_FEED']:      (0.0, -0.35, -0.36, 0.12),
        G['DN_OTHER']:     (0.3, 0.3, -0.3, 0.12),
        G['ASCENDING']:    (0.2, -0.1, 0.32, 0.16),
        G['MOTOR']:        (0.0, -0.4, -0.4, 0.08),
        G['CENTRAL']:      (0.15, 0.0, 0.0, 0.35),
        G['OTHER']:        (0.15, 0.0, 0.0, 0.35),
    }
    for gi, (cx, cy, cz, r) in region.items():
        m = np.where(g == gi)[0]
        if len(m) == 0:
            continue
        u = rng.normal(size=(len(m), 3))
        u /= np.linalg.norm(u, axis=1, keepdims=True) + 1e-9
        rr = r * rng.uniform(0.15, 1.0, size=(len(m), 1)) ** (1 / 3)
        pos[m] = np.array([cx, cy, cz]) + u * rr
    # 半球分开：side
    side = n['side'].fillna('center').to_numpy()
    pos[side == 'left', 0] -= 0.02
    pos[side == 'right', 0] += 0.02
    return pos


def main():
    print('载入注释…')
    n = load_nodes()
    N = len(n)
    idx_to_i = pd.Series(np.arange(N), index=n.index)
    g = classify(n)
    print('神经元', N, '分组统计:')
    for k in sorted(set(g.tolist())):
        print(f'   {GROUP_NAMES.get(int(k),k):>10s} {int((g==k).sum()):>7d}')

    print(f'载入连接（synapse floor = {FLOOR}）…')
    pre, post, w = load_edges(idx_to_i, FLOOR)
    E = len(pre)
    print('  边数', E, ' 权重范围', w.min(), w.max())

    order = np.argsort(pre, kind='stable')
    pre, post, w = pre[order], post[order], w[order]
    offsets = np.zeros(N + 1, dtype=np.int64)
    np.add.at(offsets, pre + 1, 1)
    offsets = np.cumsum(offsets).astype(np.int32)

    wmax = int(np.abs(w).max())
    wclip = int(min(32767, wmax))
    w16 = np.clip(w, -wclip, wclip).astype(np.int16)
    clipped = int((np.abs(w) > wclip).sum())

    pos = layout(n, g)
    side = n['side'].fillna('center').map({'left': 0, 'right': 1, 'center': 2}).fillna(2).astype(np.int8)

    types = n['cell_type'].fillna('').to_numpy()
    uniq = {}
    tnames = []
    tidx = np.zeros(N, dtype=np.int16)
    for i, t in enumerate(types):
        if t not in uniq:
            uniq[t] = len(tnames)
            tnames.append(t)
        tidx[i] = uniq[t]

    os.makedirs(OUT, exist_ok=True)
    path = os.path.join(OUT, 'flybrain.bin')
    with open(path, 'wb', buffering=1 << 20) as f:
        f.write(b'FLYBRN01')
        f.write(struct.pack('<iii', 2, N, E))
        # v0, vth, tm_ms, tsyn_ms, wsyn_mV, trefr_ms, tdelay_ms
        f.write(struct.pack('<7f', -52.0, -45.0, 20.0, 5.0, 0.275, 2.2, 1.8))
        f.write(offsets[:N + 1].astype(np.int32).tobytes())
        f.write(post.astype(np.int32).tobytes())
        f.write(w16.tobytes())
        f.write(g.astype(np.int16).tobytes())
        f.write(tidx.tobytes())
        f.write(side.astype(np.int8).to_numpy().tobytes())
        f.write(n.index.to_numpy().astype(np.int64).tobytes())
        f.write(pos.astype(np.float32).tobytes())
        f.write(struct.pack('<i', len(tnames)))
        for t in tnames:
            b = t.encode('utf-8')
            f.write(struct.pack('<h', len(b)))
            f.write(b)

    size = os.path.getsize(path)
    stat = dict(neurons=N, edges=E, floor=FLOOR, types=len(tnames), bytes=size,
                weight_clipped=clipped, wmax=wmax,
                groups={GROUP_NAMES.get(int(k), str(k)): int((g == k).sum()) for k in set(g.tolist())})
    with open(os.path.join(OUT, 'flybrain.json'), 'w') as f:
        json.dump(stat, f, indent=1, ensure_ascii=False)
    print('写出', path, f'{size/1e6:.1f} MB  类型', len(tnames), '权重截断', clipped)


if __name__ == '__main__':
    main()
