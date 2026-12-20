#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""参考实现：用 numpy 复刻 Shiu et al. 2024 的 LIF 全脑模型，
对照仓库里自带的 v630 结果（MN9 ≈ 93 Hz, ~448 个神经元放电）验证数值实现是否正确。
"""
import os, sys, json, time
import numpy as np
import pandas as pd
import pyarrow.parquet as pq

HERE = os.path.dirname(os.path.abspath(__file__))
DATA = os.path.join(HERE, '..', 'data', 'Drosophila_brain_model-main')

V0, VTH, TM, TSYN, WSYN, TREF, TDLY = -52.0, -45.0, 20.0, 5.0, 0.275, 2.2, 1.8
DT = float(os.environ.get('DT', '0.1'))
T_RUN = 1000.0
R_POI = float(os.environ.get('R_POI', '150'))
F_POI = 250.0

SUGAR = [720575940624963786, 720575940630233916, 720575940637568838, 720575940638202345,
         720575940617000768, 720575940630797113, 720575940632889389, 720575940621754367,
         720575940621502051, 720575940640649691, 720575940639332736, 720575940616885538,
         720575940639198653, 720575940620900446, 720575940617937543, 720575940632425919,
         720575940633143833, 720575940612670570, 720575940628853239, 720575940629176663,
         720575940611875570]
MN9 = 720575940660219265


def build(comp_csv, con_parquet):
    comp = pd.read_csv(comp_csv, index_col=0)
    idx = pd.Series(np.arange(len(comp)), index=comp.index)
    df = pq.read_table(con_parquet).to_pandas()
    pre = idx.reindex(df.Presynaptic_ID).to_numpy()
    post = idx.reindex(df.Postsynaptic_ID).to_numpy()
    w = df['Excitatory x Connectivity'].to_numpy() * WSYN
    ok = ~(np.isnan(pre) | np.isnan(post))
    pre, post, w = pre[ok].astype(np.int64), post[ok].astype(np.int64), w[ok].astype(np.float32)
    o = np.argsort(pre, kind='stable')
    pre, post, w = pre[o], post[o], w[o]
    off = np.zeros(len(comp) + 1, np.int64)
    np.add.at(off, pre + 1, 1)
    off = np.cumsum(off)
    return comp, post, w, off


def run(comp, post, w, off, seed=0):
    N = len(comp)
    rng = np.random.default_rng(seed)
    idx = pd.Series(np.arange(N), index=comp.index)
    exc = idx.reindex(SUGAR).to_numpy().astype(np.int64)
    mn9 = int(idx.reindex([MN9]).to_numpy()[0])

    v = np.full(N, V0, np.float32)
    g = np.zeros(N, np.float32)
    tref = np.full(N, TREF, np.float32)
    tref[exc] = 0.0
    refc = np.zeros(N, np.float32)

    ndly = max(1, int(round(TDLY / DT)))
    ring = [np.zeros(N, np.float32) for _ in range(ndly)]
    st = 0
    nstep = int(T_RUN / DT)
    spike_count = np.zeros(N, np.int32)
    p_poi = R_POI * DT / 1000.0
    wpoi = WSYN * F_POI

    for s in range(nstep):
        g += ring[st]
        ring[st][:] = 0.0

        # 外部驱动（Poisson，直接加到 v，与 model.py 的 target_var='v' 一致）
        hit = rng.random(len(exc)) < p_poi
        if hit.any():
            v[exc[hit]] += wpoi

        live = refc <= 0
        v[live] += DT / TM * (V0 - v[live] + g[live])
        g[live] -= DT / TSYN * g[live]

        sp = np.flatnonzero((v > VTH) & (refc <= 0))
        if sp.size:
            spike_count[sp] += 1
            v[sp] = V0
            g[sp] = 0.0
            refc[sp] = tref[sp]
            # 事件驱动：只处理放电神经元的出边
            tgt = np.concatenate([post[off[i]:off[i + 1]] for i in sp]) if sp.size < 64 else \
                  np.concatenate([post[off[i]:off[i + 1]] for i in sp])
            ww = np.concatenate([w[off[i]:off[i + 1]] for i in sp])
            ring[(st - 1) % ndly] += np.bincount(tgt, weights=ww, minlength=N).astype(np.float32)
        refc[refc > 0] -= DT
        st = (st + 1) % ndly
    return spike_count, mn9


if __name__ == '__main__':
    t0 = time.time()
    comp, post, w, off = build(os.path.join(DATA, '2023_03_23_completeness_630_final.csv'),
                               os.path.join(DATA, '2023_03_23_connectivity_630_final.parquet'))
    print('N', len(comp), 'E', len(post), f'build {time.time()-t0:.1f}s')
    rates = []
    for seed in range(3):
        sc, mn9 = run(comp, post, w, off, seed)
        act = int((sc > 0).sum())
        r = sc / (T_RUN / 1000.0)
        rates.append((act, r[mn9], int(sc.sum())))
        print(f'seed{seed}: 放电神经元 {act}, MN9 {r[mn9]:.1f} Hz, 总锋电位 {int(sc.sum())}')
    a = np.array([x[1] for x in rates])
    print(f'\nMN9 平均 {a.mean():.1f} Hz (论文附带结果 93.3 Hz)')
    print(f'活跃神经元平均 {np.mean([x[0] for x in rates]):.0f} (论文 448)')
