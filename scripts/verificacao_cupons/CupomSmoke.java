package br.com.anima.nuPrecin.cupom;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.math.BigDecimal;
import java.util.Map;
public final class CupomSmoke {
  static void check(boolean ok,String label){if(!ok) throw new AssertionError(label); System.out.println("PASSOU: "+label);}
  static String key(String cnpj){
    String prefix="52"+LocalDate.now(ZoneId.of("America/Sao_Paulo")).format(DateTimeFormatter.ofPattern("yyMM"))+cnpj+"65001000000001100000001";
    int sum=0,w=2; for(int i=42;i>=0;i--){sum+=(prefix.charAt(i)-48)*w; w=w==9?2:w+1;}
    int dv=11-sum%11;return prefix+(dv>=10?0:dv);
  }
  static void reject(Runnable op,String label){try{op.run();}catch(CupomException e){check(true,label);return;}throw new AssertionError(label);}
  public static void main(String[] args){
    check(CupomEstados.ufs().length==27,"27 UFs cadastradas");
    check(CupomUrl.validCnpj("11222333000181"),"CNPJ numerico");
    check(CupomUrl.validCnpj("00000000E08G12"),"CNPJ alfanumerico — exemplo RFB");
    check(!CupomUrl.validCnpj("00000000E08G13"),"DV invalido");
    String root="https://nfeweb.sefaz.go.gov.br/nfeweb/sites/nfce/danfeNFCe?p=";
    String k=key("11222333000181");
    String qr=root+k+"|3|1";
    check(CupomUrl.parse(qr).chave().equals(k),"QR v3");
    String alpha=key("00000000E08G12");
    check(CupomUrl.parse(root+alpha+"|3|1").chave().equals(alpha),"chave alfanumerica");
    reject(()->CupomUrl.parse(qr.replace("nfeweb.sefaz.go.gov.br","127.0.0.1")),"SSRF bloqueado");
    reject(()->CupomUrl.parse(qr.replace("|3|1","|3|2")),"homologacao rejeitada");
    reject(()->CupomUrl.parse(qr+"&redirect=http://localhost"),"parametro extra rejeitado");
    var addr=Map.<String,Object>of("logradouro","Av. Minas Gerais","numero","2901","cidade","Ituiutaba","estado","MG","cep","38300001");
    check(CupomImportService.sameAddress(addr,"Avenida Minas Gerais","2901","Ituiutaba","MG","38300-001"),"endereco equivalente");
    check(!CupomImportService.sameAddress(addr,"Avenida Minas Gerais","2902","Ituiutaba","MG","38300001"),"outra filial");
    check(!CupomImportService.sameAddress(addr,"Avenida Minas Gerais","2901","Ituiutaba","ES","38300001"),"outra UF");
    check(!CupomImportService.sameAddress(addr,"Avenida Minas Gerais","2901","Ituiutaba","MG","38304285"),"CEP conflitante");
    String emitted=OffsetDateTime.now(ZoneOffset.ofHours(-3)).minusSeconds(1).format(DateTimeFormatter.ISO_OFFSET_DATE_TIME);
    String xml="""
    <nfeProc xmlns="http://www.portalfiscal.inf.br/nfe"><NFe><infNFe Id="NFe%s"><ide><mod>65</mod><tpAmb>1</tpAmb><cUF>52</cUF><dhEmi>%s</dhEmi></ide><emit><CNPJ>11222333000181</CNPJ><xNome>Mercado TESTE</xNome><enderEmit><xLgr>Rua Teste</xLgr><nro>10</nro><xBairro>Centro</xBairro><xMun>Goiânia</xMun><UF>GO</UF><CEP>74000000</CEP></enderEmit></emit><dest><CPF>00000000000</CPF><xNome>Nome consumidor TESTE</xNome></dest><det nItem="1"><prod><cProd>A1</cProd><cEAN>SEM GTIN</cEAN><xProd>Arroz teste</xProd><uCom>UND</uCom><qCom>2</qCom><vUnCom>5.49</vUnCom><vProd>10.98</vProd></prod></det></infNFe></NFe><protNFe><infProt><cStat>100</cStat><chNFe>%s</chNFe><nProt>152260000000001</nProt></infProt></protNFe></nfeProc>
    """.formatted(k,emitted,k);
    var parser=new CupomParser();var url=CupomUrl.parse(qr);var d=parser.parse(xml,url);
    check(d.itens().size()==1&&d.itens().get(0).valorUnitario().compareTo(new BigDecimal("5.49"))==0&&d.itens().get(0).unidade().equals("UN"),"XML, quantidade, preco unitario");
    check(!d.toString().contains("Nome consumidor TESTE"),"dados consumidor omitidos");
    reject(()->parser.parse(xml.replace("<cStat>100","<cStat>101"),url),"cancelamento rejeitado");
    reject(()->parser.parse(xml.replace("<vProd>10.98","<vProd>9.98"),url),"total divergente rejeitado");
    reject(()->parser.parse(xml.replace("<vProd>10.98</vProd>","<vProd>10.98</vProd><vDesc>1.00</vDesc>"),url),"desconto requer revisao");
    reject(()->parser.parse("<!DOCTYPE nfeProc [<!ENTITY xxe SYSTEM 'file:///etc/passwd'>]>"+xml,url),"XXE bloqueado");
  }
}
