package br.com.anima.nuPrecin.cupom;

import br.com.anima.nuPrecin.produto.CodigoProduto;
import br.com.anima.nuPrecin.security.CurrentUserService;
import java.text.Normalizer;
import java.time.OffsetDateTime;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CupomImportService {
  private final JdbcTemplate db;
  private final CurrentUserService users;

  public record Resultado(boolean jaImportado, Long estabelecimentoId, int produtosCriados,
                          int precosRegistrados, String mensagem) {}

  public CupomImportService(JdbcTemplate db, CurrentUserService users) {
    this.db = db;
    this.users = users;
  }

  @Transactional(readOnly = true)
  public Optional<Resultado> imported(String key) {
    users.getRequiredUser();
    return db.query("SELECT id_estabelecimento, produtos_criados, precos_registrados FROM cupons_importados WHERE chave=?",
        (rs,n) -> new Resultado(true,rs.getLong(1),rs.getInt(2),rs.getInt(3),
            "Este cupom já foi registrado. Nenhum item foi duplicado."),key).stream().findFirst();
  }

  @Transactional
  public Resultado save(CupomDados receipt) {
    long user = users.getRequiredUser().getId();
    // Rede e parser foram executados antes da transação. A ordem dos locks segue a carga oficial.
    lockCatalog();
    var previous = imported(receipt.chave());
    if (previous.isPresent()) return previous.get();
    if (!CupomUrl.validCnpj(receipt.cnpj()) || !receipt.chave().substring(6,20).equals(receipt.cnpj())
        || receipt.emitidoEm().isAfter(OffsetDateTime.now()) || receipt.itens().isEmpty())
      throw CupomParser.unsupported();
    long market = resolveMarket(receipt,user);
    db.update("""
        INSERT INTO cupons_importados(chave,cnpj,emitido_em,id_usuario,id_estabelecimento)
        VALUES (?,?,?,?,?)
        """,receipt.chave(),receipt.cnpj(),receipt.emitidoEm(),user,market);
    int created=0, count=0;
    for (CupomDados.Item i : receipt.itens()) {
      Resolution product=resolveProduct(receipt.cnpj(),i,user);
      if (product.created()) created++;
      db.update("""
          INSERT INTO precos_observados(chave_cupom,item_cupom,id_produto,id_estabelecimento,
           id_usuario,valor,quantidade,unidade,observado_em,registrado_em,origem,enquanto_durar_estoque)
          VALUES (?,?,?,?,?,?,?,?,?,CURRENT_TIMESTAMP,'CUPOM',FALSE)
          """,receipt.chave(),i.numero(),product.id(),market,user,i.valorUnitario(),i.quantidade(),
          i.unidade(),receipt.emitidoEm());
      count++;
    }
    db.update("UPDATE cupons_importados SET produtos_criados=?,precos_registrados=? WHERE chave=?",
        created,count,receipt.chave());
    return new Resultado(false,market,created,count,"Cupom registrado com a filial e a data da compra.");
  }

  private void lockCatalog() {
    db.execute("LOCK TABLE estabelecimentos, enderecos, produtos, cupons_sku_produto IN SHARE ROW EXCLUSIVE MODE");
  }

  private static final String MARKETS = """
      SELECT e.id,e.ativo,e.nome,e.cnpj,e.tipo,a.logradouro,a.numero,a.cidade,a.estado,a.cep
      FROM estabelecimentos e JOIN enderecos a ON a.id=e.id_endereco
      """;

  private long resolveMarket(CupomDados r,long user) {
    var known=db.queryForList(MARKETS+" WHERE e.cnpj=?",r.cnpj());
    if (!known.isEmpty()) {
      var m=known.get(0);
      if (!Boolean.TRUE.equals(m.get("ativo"))) throw conflict("MERCADO_INATIVO");
      if (!sameAddress(m,r.logradouro(),r.numero(),r.cidade(),r.estado(),r.cep()))
        throw conflict("ENDERECO_DIVERGENTE");
      return number(m,"id");
    }
    // Uma filial sem CNPJ na mesma cidade pode ser a própria loja com grafia histórica.
    // Sem vinculação prévia, não criamos uma segunda loja por semelhança de nome.
    var legacy=db.queryForList(MARKETS+" WHERE e.cnpj IS NULL AND UPPER(a.estado)=?",r.estado());
    if (legacy.stream().anyMatch(m->norm(m.get("cidade")).equals(norm(r.cidade()))))
      throw conflict("VINCULAR_CNPJ");
    var located=db.queryForList(MARKETS+" WHERE UPPER(a.estado)=?",r.estado());
    if (located.stream().anyMatch(m->sameAddress(m,r.logradouro(),r.numero(),r.cidade(),r.estado(),r.cep())))
      throw conflict("ENDERECO_JA_CADASTRADO");
    // Para cadastro automático novo, exigimos RFB de varejo e endereço fiscal concordante.
    // Ausência de RFB ou conflito requer revisão; NFC-e de outros ramos não vira supermercado.
    var source=rfb(r.cnpj());
    if (source.isEmpty() || !sameAddress(source.get(),r.logradouro(),r.numero(),r.cidade(),r.estado(),r.cep()))
      throw conflict("FILIAL_REQUER_REVISAO");
    var f=source.get();
    if ("IGNORADO".equals(f.get("revisao")) || f.get("id_estabelecimento")!=null)
      throw conflict("FILIAL_REQUER_REVISAO");
    Long address=db.queryForObject("""
        INSERT INTO enderecos(logradouro,numero,bairro,cidade,estado,cep)
        VALUES (?,?,?,?,?,?) RETURNING id
        """,Long.class,r.logradouro(),r.numero(),r.bairro(),r.cidade(),r.estado(),
        r.cep().isBlank()?f.get("cep"):r.cep());
    Long id=db.queryForObject("""
        INSERT INTO estabelecimentos(nome,cnpj,tipo,ativo,id_endereco,id_usuario)
        VALUES (?,?,?,TRUE,?,?) RETURNING id
        """,Long.class,r.nome(),r.cnpj(),"4712100".equals(f.get("cnae"))?"MERCADO":"SUPERMERCADO",address,user);
    db.update("""
        UPDATE catalogo_nacional_rfb SET revisao='VINCULADO',id_estabelecimento=?
        WHERE cnpj=? AND competencia=? AND revisao='PENDENTE'
        """,id,r.cnpj(),f.get("competencia"));
    return id;
  }

  private Optional<Map<String,Object>> rfb(String cnpj) {
    return db.queryForList("""
        SELECT competencia,cnae,logradouro,numero,cidade,uf AS estado,cep,revisao,id_estabelecimento
        FROM catalogo_nacional_rfb
        WHERE cnpj=? AND competencia=(SELECT max(competencia) FROM catalogo_nacional_rfb)
        """,cnpj).stream().findFirst();
  }

  @Transactional
  public void linkCnpj(Long id,String cnpj) {
    if (!users.isAdmin()) throw new CupomException(403,"ADMIN_NECESSARIO","Somente administrador pode vincular CNPJ.");
    if (!CupomUrl.validCnpj(cnpj)) throw CupomParser.unsupported();
    lockCatalog();
    var m=db.queryForList(MARKETS+" WHERE e.id=? AND e.ativo",id).stream().findFirst()
        .orElseThrow(()->new CupomException(404,"MERCADO_NAO_ENCONTRADO","Filial ativa não localizada."));
    if (cnpj.equals(m.get("cnpj"))) return;
    if (m.get("cnpj")!=null) throw conflict("CNPJ_JA_VINCULADO");
    var f=rfb(cnpj).orElseThrow(()->conflict("FILIAL_REQUER_REVISAO"));
    if (!sameAddress(m,string(f,"logradouro"),string(f,"numero"),string(f,"cidade"),string(f,"estado"),string(f,"cep"))
        || "IGNORADO".equals(f.get("revisao"))
        || f.get("id_estabelecimento")!=null) throw conflict("ENDERECO_DIVERGENTE");
    if (!db.queryForList("SELECT id FROM estabelecimentos WHERE cnpj=?",cnpj).isEmpty())
      throw conflict("CNPJ_JA_VINCULADO");
    db.update("UPDATE estabelecimentos SET cnpj=? WHERE id=?",cnpj,id);
    db.update("""
        UPDATE catalogo_nacional_rfb SET revisao='VINCULADO',id_estabelecimento=?
        WHERE cnpj=? AND competencia=? AND revisao='PENDENTE'
        """,id,cnpj,f.get("competencia"));
  }

  private record Resolution(long id,boolean created) {}

  private Resolution resolveProduct(String cnpj,CupomDados.Item i,long user) {
    var alias=db.queryForList("""
        SELECT s.id_produto,s.unidade,s.nome,p.codigo_de_barras,p.ativo
        FROM cupons_sku_produto s JOIN produtos p ON p.id=s.id_produto WHERE s.cnpj=? AND s.codigo=?
        """,cnpj,i.codigo());
    var matches=i.gtin()==null?List.<Map<String,Object>>of():db.queryForList("""
        SELECT id,codigo_de_barras,ativo FROM produtos
        WHERE codigo_de_barras ~ '^([0-9]{8}|[0-9]{12,14})$'
          AND lpad(codigo_de_barras,14,'0')=?
        ""","0".repeat(14-i.gtin().length())+i.gtin());
    if (matches.size()>1) throw conflict("GTIN_AMBIGUO");
    if (i.gtin()!=null && !"UN".equals(i.unidade())) throw conflict("UNIDADE_DIVERGENTE");
    if (!alias.isEmpty()) {
      var a=alias.get(0); long id=number(a,"id_produto");
      if (!Boolean.TRUE.equals(a.get("ativo")) || !i.unidade().equals(a.get("unidade")))
        throw conflict("SKU_REQUER_REVISAO");
      if (i.gtin()==null && !norm(a.get("nome")).equals(norm(i.nome())))
        throw conflict("CODIGO_REUTILIZADO");
      // Não promovemos automaticamente produto local a GTIN mundial; requer revisão.
      if (i.gtin()!=null && (a.get("codigo_de_barras")==null
          || !CodigoProduto.variantes(i.gtin()).contains(a.get("codigo_de_barras"))
          || matches.size()!=1 || number(matches.get(0),"id")!=id))
        throw conflict("GTIN_DIVERGENTE");
      return new Resolution(id,false);
    }
    long id; boolean created=matches.isEmpty();
    if (!created) {
      var p=matches.get(0);
      if (!Boolean.TRUE.equals(p.get("ativo"))) throw conflict("PRODUTO_INATIVO");
      id=number(p,"id");
    } else {
      id=db.queryForObject("""
          INSERT INTO produtos(nome,descricao,codigo_de_barras,categoria,ativo,id_usuario)
          VALUES (?,?,?,'OUTRO',TRUE,?) RETURNING id
          """,Long.class,i.nome(),i.nome(),i.gtin(),user);
    }
    db.update("INSERT INTO cupons_sku_produto(cnpj,codigo,id_produto,unidade,nome) VALUES (?,?,?,?,?)",
        cnpj,i.codigo(),id,i.unidade(),i.nome());
    return new Resolution(id,created);
  }

  private static long number(Map<String,Object> m,String k) {return ((Number)m.get(k)).longValue();}
  private static String string(Map<String,Object> m,String k) {var v=m.get(k);return v==null?"":v.toString();}
  static String norm(Object v) {
    return Normalizer.normalize(v==null?"":v.toString(),Normalizer.Form.NFD)
        .replaceAll("\\p{M}","").toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]+"," ").strip();
  }
  static String street(Object v) {
    return norm(v).replaceFirst("^AV ","AVENIDA ").replaceFirst("^R ","RUA ")
        .replaceFirst("^ROD ","RODOVIA ").replaceFirst("^PC ","PRACA ");
  }
  static boolean sameAddress(Map<String,Object> m,String rua,String num,String city,String uf,String cep) {
    String a=norm(m.get("numero")).replaceFirst("^0+(?=[0-9])",""),b=norm(num).replaceFirst("^0+(?=[0-9])",""), x=string(m,"cep").replaceAll("[^0-9]",""),y=(cep==null?"":cep).replaceAll("[^0-9]","");
    return !a.isBlank() && a.equals(b) && !street(rua).isBlank() && street(m.get("logradouro")).equals(street(rua))
        && norm(m.get("cidade")).equals(norm(city)) && !norm(city).isBlank()
        && norm(m.get("estado")).equals(norm(uf)) && (x.isBlank() || y.isBlank() || x.equals(y));
  }
  private static CupomException conflict(String code) {
    return new CupomException(409,code,"Cadastro fiscal ou produto exige revisão. Nenhuma parte do cupom foi gravada.");
  }
}
