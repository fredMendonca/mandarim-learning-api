"""Análise do experimento #3 (crossover FSRS-4.5). Lê o banco e recalcula tudo de forma independente da API."""
import re, psycopg2, os, itertools, statistics
from collections import Counter
os.chdir(r'c:\Users\Samsung\Documents\workspacemandarim\mandarim-learning-api')
yml = open(r'src/main/resources/application.yml', encoding='utf-8').read()
user = re.search(r'username:\s*(\S+)', yml).group(1)
pwd = re.search(r'password:\s*(\S+)', yml).group(1)
out = []

def perm(d):
    obs = abs(sum(d)); cnt = 0; tot = 0
    for s in itertools.product([1, -1], repeat=len(d)):
        tot += 1
        if abs(sum(a * b for a, b in zip(s, d))) >= obs - 1e-9:
            cnt += 1
    return cnt, tot

def resumo(nome, xs):
    out.append(f"{nome}: valores={xs} media={statistics.mean(xs):.2f} dp={statistics.stdev(xs):.2f}")

def comparar(nome, a, c):
    d = [x - y for x, y in zip(a, c)]
    cnt, tot = perm(d)
    sd = statistics.stdev(d)
    out.append(f"{nome}: dif={d} media={statistics.mean(d):.2f} dp={sd:.2f} dz={statistics.mean(d)/sd:.3f} "
               f"p={cnt}/{tot}={cnt/tot:.4f} favor_A={sum(x>0 for x in d)} favor_C={sum(x<0 for x in d)} empates={sum(x==0 for x in d)}")

c = psycopg2.connect(host='localhost', port=5433, dbname='mandarim_db', user=user, password=pwd)
cur = c.cursor()
cur.execute("set search_path to mandarim")
cur.execute("""select p.codigo, p.lista_adaptativa, i.lista, t.fase, t.correta, t.conteudo_id
               from experimento_testes t
               join experimento_participantes p on p.id=t.participante_id
               join experimento_itens i on i.conteudo_id=t.conteudo_id and i.experimento_id=3
               where p.experimento_id=3""")
S = Counter(); N = Counter(); R = {}; LA = {}
for cod, la, lista, fase, ok, cid in cur.fetchall():
    cond = 'A' if lista == la else 'C'
    LA[cod] = la
    N[(cod, cond, fase)] += 1
    S[(cod, cond, fase)] += 1 if ok else 0
    R[(cod, cid, fase)] = (ok, cond, lista)
cods = sorted(LA)
assert all(N[(k, cnd, f)] == 20 for k in cods for cnd in 'AC' for f in ('PRE', 'POS', 'RETENCAO'))
pct = lambda k, cnd, f: S[(k, cnd, f)] * 5.0
for f in ('PRE', 'POS', 'RETENCAO'):
    resumo(f'acerto A {f}', [pct(k, 'A', f) for k in cods])
    resumo(f'acerto C {f}', [pct(k, 'C', f) for k in cods])
gA = lambda f: [pct(k, 'A', f) - pct(k, 'A', 'PRE') for k in cods]
gC = lambda f: [pct(k, 'C', f) - pct(k, 'C', 'PRE') for k in cods]
resumo('ganho A pos', gA('POS')); resumo('ganho C pos', gC('POS'))
resumo('ganho A ret', gA('RETENCAO')); resumo('ganho C ret', gC('RETENCAO'))
out.append('PRINCIPAIS')
comparar('ganho pos', gA('POS'), gC('POS'))
comparar('ganho ret', gA('RETENCAO'), gC('RETENCAO'))
out.append('SECUNDARIOS')
comparar('acerto pos', [pct(k, 'A', 'POS') for k in cods], [pct(k, 'C', 'POS') for k in cods])
comparar('acerto ret', [pct(k, 'A', 'RETENCAO') for k in cods], [pct(k, 'C', 'RETENCAO') for k in cods])
# listas
for L in ('X', 'Y'):
    tot = sum(1 for (k, cid, f), (ok, cnd, lista) in R.items() if f == 'PRE' and lista == L and ok)
    out.append(f'pre lista {L}: {tot}/120 = {tot/1.2:.1f}%')
# transicoes
tr = Counter()
for (k, cid, f), (ok, cnd, lista) in R.items():
    if f == 'PRE':
        tr[(cnd, ok, R[(k, cid, 'POS')][0], R[(k, cid, 'RETENCAO')][0])] += 1
out.append('transicoes (cond, pre, pos, ret): ' + repr(sorted(tr.items())))
cur.execute("""select p.codigo, e.condicao, count(*) from experimento_estudos e
               join experimento_participantes p on p.id=e.participante_id where p.experimento_id=3 group by 1,2 order by 1,2""")
out.append('exposicoes: ' + repr(cur.fetchall()))
cur.execute("""select p.codigo, count(*) from experimento_testes t join experimento_participantes p on p.id=t.participante_id
               where p.experimento_id=3 and t.fase='POS' and coalesce(trim(t.resposta),'')='' group by 1 order by 1""")
out.append('vazias POS (todas condicoes): ' + repr(cur.fetchall()))
cur.execute("""select case when i.lista=p.lista_adaptativa then 'A' else 'C' end, t.fase, count(*)
               from experimento_testes t join experimento_participantes p on p.id=t.participante_id
               join experimento_itens i on i.conteudo_id=t.conteudo_id and i.experimento_id=3
               where p.experimento_id=3 and coalesce(trim(t.resposta),'')='' group by 1,2 order by 1,2""")
out.append('vazias por cond/fase: ' + repr(cur.fetchall()))
out.append('sequencias: ' + repr(LA))
open('_an3.log', 'w', encoding='utf-8').write('\n'.join(out))
