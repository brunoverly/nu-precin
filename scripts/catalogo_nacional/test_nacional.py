import csv,io,json,sqlite3,sys,tempfile,unittest,zipfile
from pathlib import Path
from rfb import open_db, extract, export, manifest, DEFAULT_MANIFEST
from publicar_filiais import approved,generate
from fontes import products, nfce
from feed_revisado import make
from gerar_carga import validate

class Nacional(unittest.TestCase):
    def setUp(self):self.tmp=tempfile.TemporaryDirectory();self.d=Path(self.tmp.name)
    def tearDown(self):self.tmp.cleanup()
    def archive(self,name,rows):
        buf=io.StringIO();w=csv.writer(buf,delimiter=";");w.writerows(rows)
        p=self.d/name
        with zipfile.ZipFile(p,"w") as z:z.writestr("data.csv",buf.getvalue().encode("latin-1"))
        return p
    def test_manifesto(self):
        comp,entries=manifest(DEFAULT_MANIFEST)
        self.assertEqual(comp,"2026-12");self.assertEqual(len(entries),21)
    def test_rfb_checkpoint_filtro(self):
        db=open_db(self.d/"db.sqlite","2026-12",{"MG"})
        extract(db,self.archive("Municipios.zip",[["1","BELO HORIZONTE"]]),{"MG"})
        row=["04641376","0011","08","2","SUPERMERCADOS BH","02","20260101","","","","","4711302","","RUA","TESTE","10","","CENTRO","30100000","MG","1"]
        other=row.copy();other[5]="08";other[1]="0027";other[2]="75"
        p=self.archive("Estabelecimentos7.zip",[row,other])
        self.assertTrue(extract(db,p,{"MG"}));self.assertFalse(extract(db,p,{"MG"}))
        self.assertEqual(db.execute("select count(*) from filiais").fetchone()[0],1)
        out=self.d/"output.csv";export(db,out)
        with out.open(encoding="utf-8-sig") as f:self.assertEqual(len(list(csv.DictReader(f,delimiter=";"))),1)
        db.close()
    def test_lote_real(self):
        data=json.loads(Path(__file__).with_name("lote-rfb-2026-12-parcial.json").read_text(encoding="utf-8"))
        self.assertEqual(len(validate(data)["filiais"]),17);self.assertFalse(data["precos"])
    def test_off_apenas_brasil(self):
        p=self.d/"food.tsv";p.write_text("code\tproduct_name\tbrands\tcountries_tags\n7896102503708\tKetchup\tHeinz\ten:brazil\n7896102503708\tKetchup\tHeinz\ten:france\n000\tX\tX\ten:brazil\n")
        self.assertEqual(len(list(products(p))),1)
    def test_nfce_rejeita_xml_inseguro(self):
        p=self.d/"x.xml";p.write_text("<!DOCTYPE x [<!ENTITY e SYSTEM 'file:///etc/passwd'>]><x>&e;</x>")
        with self.assertRaises(ValueError):list(nfce(p))
    def test_feed_nao_publica_sem_cnpj(self):
        r=dict(decisao="APROVAR",fonte_tipo="PARCEIRO_AUTORIZADO",gtin="7896102503708",nome="Ketchup",marca="Heinz",descricao="Ketchup",quantidade="397",unidade="G",categoria="MERCEARIA",fonte_produto="https://example.invalid/product",observado_em="2026-12-19T12:00:00-03:00",valor="10.00",cnpj="04641376001108")
        with self.assertRaises(ValueError):make({"estabelecimentos":{"registros":[]}},[r],"teste")
    def test_sql_padrao_rollback(self):
        self.assertTrue(generate([],1).endswith("ROLLBACK;\n"))
    def test_sem_decisao_nao_publica(self):
        p=self.d/"r.csv";p.write_text("decisao;cnpj\n;04641376001108\n")
        with self.assertRaises(ValueError):approved(p)

if __name__=="__main__":unittest.main()
