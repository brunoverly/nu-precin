package br.com.anima.nuPrecin.cupom;

import br.com.anima.nuPrecin.preco.PrecoObservadoRepository;
import br.com.anima.nuPrecin.security.CurrentUserService;
import br.com.anima.nuPrecin.usuario.Usuario;
import java.math.BigDecimal;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Apenas em schema isolado de testes migrado V29/V30 com usuário 1 de teste. */
public class CupomBancoSmoke {
  static void check(boolean ok,String label){if(!ok)throw new AssertionError(label);System.out.println("PASSOU: "+label);}
  static String key(String cnpj,int n){
    String p="52"+LocalDate.now(ZoneId.of("America/Sao_Paulo")).format(DateTimeFormatter.ofPattern("yyMM"))+
       cnpj+"650010000000011"+String.format("%08d",n);
    check(p.length()==43,"comprimento chave de fixture");
    int sum=0,w=2;for(int i=42;i>=0;i--){sum+=(p.charAt(i)-48)*w;w=w==9?2:w+1;}return p+(sum%11<2?0:11-sum%11);
  }
  static CupomDados.Item item(int n,String code,String gtin,String desc,String unit,String price){
    var v=new BigDecimal(price);return new CupomDados.Item(n,code,gtin,desc,unit,BigDecimal.ONE,v,v);
  }
  static CupomDados receipt(String cnpj,String num,int n,OffsetDateTime date,CupomDados.Item... items){
    return new CupomDados(key(cnpj,n),cnpj,"Mercado de teste","Rua Teste",num,"Centro","Goiânia","GO","74000000",date,List.of(items));
  }
  public static void main(String[] args) {
    var ds=new DriverManagerDataSource(args[0],args[1],"");
    var db=new JdbcTemplate(ds);
    if(!"audit30".equals(db.queryForObject("select current_schema()",String.class)))
      throw new IllegalStateException("Use exclusivamente schema audit30 local");
    var tx=new TransactionTemplate(new DataSourceTransactionManager(ds));
    var user=new Usuario();user.setId(1L);user.setAtivo(true);
    var importer=new CupomImportService(db,new CurrentUserService(){@Override public Usuario getRequiredUser(){return user;}});
    String a="11222333000181", b="04641376000136";
    long x=db.queryForObject("INSERT INTO enderecos(logradouro,numero,bairro,cidade,estado,cep) VALUES ('Rua Teste','10','Centro','Goiânia','GO','74000000') RETURNING id",Long.class);
    long y=db.queryForObject("INSERT INTO enderecos(logradouro,numero,bairro,cidade,estado,cep) VALUES ('Rua Teste','20','Centro','Goiânia','GO','74000000') RETURNING id",Long.class);
    long first=db.queryForObject("INSERT INTO estabelecimentos(nome,tipo,ativo,id_endereco,id_usuario,cnpj) VALUES ('Mercado de teste','SUPERMERCADO',true,?,1,?) RETURNING id",Long.class,x,a);
    long second=db.queryForObject("INSERT INTO estabelecimentos(nome,tipo,ativo,id_endereco,id_usuario,cnpj) VALUES ('Mercado de teste','SUPERMERCADO',true,?,1,?) RETURNING id",Long.class,y,b);
    OffsetDateTime now=OffsetDateTime.now().minusMinutes(1);
    var r=receipt(a,"10",1,now,item(1,"GLOBAL","7893000632073","Pizza TESTE","UN","18.9"),item(2,"LOCAL",null,"Item exclusivo A","KG","4.5"));
    var one=tx.execute(status->importer.save(r));
    check(one.estabelecimentoId()==first&&one.produtosCriados()==2&&one.precosRegistrados()==2,"cupom atribuido à filial e produtos");
    var repeat=tx.execute(status->importer.save(r));
    check(repeat.jaImportado()&&db.queryForObject("select count(*) from precos_observados",Integer.class)==2,"reimportacao idempotente");
    var r2=receipt(b,"20",2,now,item(1,"OUTRO","7893000632073","Pizza TESTE B","UN","16.90"),
        item(2,"LOCAL",null,"Item exclusivo B","KG","5"));
    var two=tx.execute(status->importer.save(r2));
    check(two.estabelecimentoId()==second&&two.produtosCriados()==1,"GTIN compartilhado e SKU local separado");
    long pid=db.queryForObject("select id from produtos where codigo_de_barras='7893000632073'",Long.class);
    check(db.queryForObject("select count(distinct id_estabelecimento) from precos_observados where id_produto=?",Integer.class,pid)==2,"precos do GTIN isolados por filial");
    try{tx.execute(status->importer.save(receipt(a,"20",3,now,item(1,"X",null,"X","UN","2"))));throw new AssertionError("endereco");}
    catch(CupomException e){check(e.code.equals("ENDERECO_DIVERGENTE"),"CNPJ nao aceita outro endereco");}
    try{tx.execute(status->importer.save(receipt(a,"10",4,now,item(1,"NEW",null,"novo TESTE","UN","2"),item(2,"LOCAL",null,"reutilizado","KG","2"))));throw new AssertionError("rollback");}
    catch(CupomException e){check(e.code.equals("CODIGO_REUTILIZADO"),"SKU reutilizado requer revisao");}
    check(db.queryForObject("select count(*) from cupons_importados",Integer.class)==2&&db.queryForObject("select count(*) from produtos",Integer.class)==3,"rollback integral em item invalido");
    db.update("INSERT INTO precos_observados(id_produto,id_estabelecimento,id_usuario,valor,observado_em,registrado_em,origem) VALUES (?,?,1,20,now()-interval '2 days',now(),'MANUAL')",pid,first);
    var named=new NamedParameterJdbcTemplate(ds);
    var filters=new HashMap<String,Object>();
    filters.put("idProduto",null);filters.put("idEstabelecimento",null);filters.put("idUsuario",null);
    filters.put("agora",OffsetDateTime.now());filters.put("limite",OffsetDateTime.now().minusDays(7));
    String q="SELECT p.* "+PrecoObservadoRepository.FILTROS_ATUAIS+" ORDER BY p.id_estabelecimento";
    filters.put("modo","MANUAL");var manual=named.queryForList(q,filters);
    check(manual.size()==1&&manual.get(0).get("origem").equals("MANUAL"),"contrato manual preservado");
    filters.put("modo","CUPOM");var coupons=named.queryForList(q,filters);
    check(coupons.size()==2&&coupons.stream().allMatch(m->m.get("unidade").equals("UN")),"fiscal por filial, exclui KG");
    filters.put("modo","REFERENCIA");var merged=named.queryForList(q,filters);
    check(merged.size()==2&&merged.stream().allMatch(m->m.get("origem").equals("CUPOM")),"referencia mais recente entre origens");
    db.update("INSERT INTO precos_observados(id_produto,id_estabelecimento,id_usuario,valor,observado_em,registrado_em,origem) VALUES (?,?,1,21,now(),now(),'MANUAL')",pid,first);
    filters.put("agora",OffsetDateTime.now());merged=named.queryForList(q,filters);
    check(merged.size()==2&&merged.get(0).get("origem").equals("MANUAL")&&merged.get(1).get("origem").equals("CUPOM"),"manual mais recente vence so na sua filial");
    filters.put("idEstabelecimento",second);check(named.queryForList(q,filters).size()==1,"filtro filial especifica");
    filters.put("idEstabelecimento",null);filters.put("limite",OffsetDateTime.now().plusDays(8));check(named.queryForList(q,filters).isEmpty(),"janela de referencia");
  }
}
