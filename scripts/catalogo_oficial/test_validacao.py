import copy
import json
import unittest
from datetime import datetime, timezone
from pathlib import Path
from gerar_carga import generate, validate, cnpj_valid, gtin_valid

class LoteOficial(unittest.TestCase):
    def setUp(self):
        self.lote=json.loads((Path(__file__).parent/"dados/lote-2026-12-20.json").read_text(encoding="utf-8"))
        self.now=datetime(2026,12,20,4,tzinfo=timezone.utc)
    def test_validacao_e_quantidades(self):
        d=validate(self.lote,self.now)
        self.assertEqual((len(d["filiais"]),len(d["produtos"]),len(d["precos"])),(191,6,60))
        self.assertEqual(sum(bool(f["cnpj"]) for f in d["filiais"]),10)
        self.assertEqual(sum(bool(f["cep"]) and not f["cep_auditoria"] for f in d["filiais"]),39)
    def test_identificadores(self):
        self.assertTrue(cnpj_valid("04641376030809"))
        self.assertFalse(cnpj_valid("04641376030800"))
        self.assertTrue(gtin_valid("7896102503708"))
        self.assertFalse(gtin_valid("7896102503700"))
    def test_preview_e_commit(self):
        self.assertTrue(generate(copy.deepcopy(self.lote),1,now=self.now).endswith("ROLLBACK;\n"))
        self.assertTrue(generate(copy.deepcopy(self.lote),1,True,self.now).endswith("COMMIT;\n"))
    def test_chave_idempotente(self):
        a=validate(copy.deepcopy(self.lote),self.now)
        b=copy.deepcopy(self.lote)
        b["precos"][0]["coletado_em"]="2026-12-20T03:12:00+00:00"
        self.assertEqual(validate(b,self.now)["precos"][0]["chave"],a["precos"][0]["chave"])
    def test_gtin_errado(self):
        self.lote["produtos"][0]["gtin"]="7896102503700"
        with self.assertRaises(ValueError):validate(self.lote,self.now)
    def test_filial_sem_vinculo(self):
        self.lote["precos"][0]["id_estabelecimento"]=99999
        with self.assertRaises(ValueError):validate(self.lote,self.now)
    def test_precos_comuns_nao_aceitam_de(self):
        self.lote["precos"][0]["origem"]="MANUAL"
        with self.assertRaises(ValueError):validate(self.lote,self.now)
    def test_injecao_preco(self):
        self.lote["precos"][0]["valor"]="1.0; DELETE FROM produtos"
        with self.assertRaises(ValueError):validate(self.lote,self.now)

if __name__=="__main__":unittest.main()
