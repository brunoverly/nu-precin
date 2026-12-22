"""Verifica a entrega 29e sem acessar rede ou banco de produção."""
import csv
import json
from pathlib import Path
import sys
import unittest
sys.path.insert(0,str(Path(__file__).resolve().parents[1]/'catalogo_oficial'))
from gerar_carga import validate, cnpj_valid

BASE=Path(__file__).parent/'dados'
class Auditoria29e(unittest.TestCase):
    def test_lote(self):
        data=json.loads((BASE/'29e/lote-29e-revisao.json').read_text(encoding='utf-8'))
        validate(data)
        self.assertEqual(len(data['filiais']),43)
        self.assertEqual(len({x['cnpj'] for x in data['filiais']}),43)
        self.assertEqual(data['produtos'],[])
        self.assertEqual(data['precos'],[])
        self.assertTrue(all(cnpj_valid(x['cnpj']) for x in data['filiais']))
    def test_preserva_anteriores(self):
        def read(path):
            with path.open(encoding='utf-8-sig') as f:
                return {x['id']:x for x in csv.DictReader(f,delimiter=';')}
        old=read(BASE/'29d/auditoria-728-reconciliada.csv')
        new=read(BASE/'29e/29e-auditoria-728.csv')
        self.assertEqual(set(old),set(new))
        self.assertEqual(len(new),728)
        self.assertEqual(sum(bool(x['cnpj_rfb']) for x in new.values()),593)
        self.assertEqual(sum(not x['cnpj_rfb'] for x in new.values()),135)
        self.assertEqual(len({x['cnpj_rfb'] for x in new.values() if x['cnpj_rfb']}),593)
        for k,v in old.items():
            if v['cnpj_rfb']:
                self.assertEqual(v,new[k])
            for field in ('id','nome','logradouro','numero','cidade','uf','cep_previo'):
                self.assertEqual(v[field],new[k][field])
if __name__=='__main__':
    unittest.main()
