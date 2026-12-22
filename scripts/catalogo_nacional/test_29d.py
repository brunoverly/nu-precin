import csv,io,json,sqlite3,unittest,collections,sys
from pathlib import Path
from datetime import datetime,timezone
sys.path.insert(0,str(Path(__file__).resolve().parents[1]/"catalogo_oficial"))
from gerar_carga import validate
from importar_stage import verify,write_sql
from publicar_filiais import approved
from feed_revisado import make

D=Path(__file__).parent/'dados/29d'
class NacionalCompleto(unittest.TestCase):
    def test_auditoria_integra(self):
        with (D/'auditoria-728-reconciliada.csv').open(encoding='utf-8-sig') as f:rows=list(csv.DictReader(f,delimiter=';'))
        self.assertEqual(len(rows),728)
        self.assertEqual(len({x['id'] for x in rows}),728)
        self.assertEqual(sum(x['situacao'].startswith('CONFIRMADO') for x in rows),550)
    def test_lote_identidade(self):
        d=validate(json.loads((D/'lote-rfb-auditoria.json').read_text(encoding='utf-8')))
        f=d['filiais'];self.assertEqual(len(f),523)
        self.assertEqual(len({x['cnpj'] for x in f}),523)
        self.assertEqual(sum(bool(x['conflito_cep']) for x in f),25)
        self.assertTrue(all(x['cep'] is None for x in f if x['conflito_cep']))
    def test_lotes_bh(self):
        pairs=set();groups=0
        for fn in sorted(D.glob('lote-bh-ofertas-*.json')):
            d=validate(json.loads(fn.read_text(encoding='utf-8')))
            self.assertLessEqual(len(d['precos']),500);groups+=1
            filiais={f['id']:f for f in d['filiais']}
            for o in d['precos']:
                pair=(o['id_estabelecimento'],o['gtin_normalizado'])
                self.assertNotIn(pair,pairs);pairs.add(pair)
                self.assertEqual(o['origem'],'PROMOCAO')
                self.assertEqual(o['fim'],'2027-01-01T02:59:59+00:00')
                f=filiais[o['id_estabelecimento']]
                self.assertTrue(f['id_loja_oficial'] and not f['conflito_cep'])
                self.assertIn(f['uf'],{'MG','ES'})
        self.assertEqual(groups,5);self.assertEqual(len(pairs),2214)
    def test_extrabom(self):
        stores=approved(D/'extrabom-filiais-revisadas.csv')
        self.assertEqual(len(stores),3);self.assertEqual(len({s['cnpj'] for s in stores}),3)
        self.assertTrue(all(x['cidade']=='Vitória' and x['cidade_rfb']=='VITORIA' for x in stores))
        sample_audit={'estabelecimentos':{'registros':[dict(id=i,idEndereco=i,nome=s['nome'],cnpj=s['cnpj'],endereco=dict(logradouro=s['logradouro'],numero=s['numero'],bairro=s['bairro'],cidade=s['cidade'],estado=s['uf'],cep=s['cep'])) for i,s in enumerate(stores,1)]}}
        with (D/'extrabom-precos-sem-clube.csv').open(encoding='utf-8-sig') as f:r=make(sample_audit,list(csv.DictReader(f,delimiter=';')),'teste-extrabom')
        self.assertEqual(len(r['precos']),6)
        self.assertEqual({x['valor'] for x in r['precos']},{'35.98','14.99'})
        self.assertTrue(all(x['origem']=='MANUAL' and x['fim'] is None for x in r['precos']))
    def test_rfb_integridade(self):
        d=json.loads((D/'rfb-resumo.json').read_text(encoding='utf-8'))
        self.assertEqual(d['integridade_sqlite'],'ok');self.assertEqual(d['filiais'],509065);self.assertEqual(d['sem_razao_social'],0)
        self.assertEqual(len(d['arquivos']),21);self.assertEqual(len(d['por_uf']),27)
        self.assertEqual(sum(x['linhas'] for x in d['arquivos'] if x['arquivo'].startswith('Estabelecimentos')),74791846)
    def test_stage_recusa_parcial(self):
        db=sqlite3.connect(':memory:')
        db.executescript("CREATE TABLE config(k TEXT,v TEXT); CREATE TABLE arquivos(nome TEXT,sha256 TEXT,linhas INTEGER,aceitas INTEGER); INSERT INTO config VALUES('competencia','2026-12'),('ufs','MG');")
        with self.assertRaises(ValueError):verify(db)
        db.close()
    def test_stage_sql(self):
        d=dict(competencia='2026-12',cnpj='04641376039857',matriz_filial='2',razao_social='EMPRESA TESTE',fantasia='Teste',cnae='4711302',logradouro='Avenida Cinco',numero='384',complemento='',bairro='Centro',cep='38300156',uf='MG',municipio_codigo='1',cidade='ITUIUTABA',arquivo='Estabelecimentos0.zip',sha256='a'*64,fonte='https://arquivos.receitafederal.gov.br/public.php/dav/files/YggdBLfdninEJX9/2026-12/Estabelecimentos0.zip')
        out=io.StringIO();self.assertEqual(write_sql(out,[d],1),1)
        self.assertTrue(out.getvalue().endswith('ROLLBACK;\n'))
        self.assertIn('ON CONFLICT(competencia,cnpj) DO NOTHING',out.getvalue())
        self.assertNotIn('INSERT INTO estabelecimentos',out.getvalue())
if __name__=='__main__':unittest.main()
