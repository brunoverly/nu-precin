package br.com.anima.nuPrecin.cupom;

import java.io.StringReader;
import java.math.BigDecimal;
import java.util.*;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.*;
import org.xml.sax.InputSource;

/** Lê o XML autorizado quando o portal o disponibiliza; não consulta webservices com certificado. */
final class CupomXmlParser {
  private CupomXmlParser() {}

  static CupomDados parse(String xml, CupomUrl qr) throws Exception {
    DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
    factory.setNamespaceAware(true);
    factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
    factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
    factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
    factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
    factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
    factory.setXIncludeAware(false);
    factory.setExpandEntityReferences(false);
    var builder = factory.newDocumentBuilder();
    builder.setErrorHandler(new org.xml.sax.helpers.DefaultHandler());
    Document doc = builder.parse(new InputSource(new StringReader(xml)));
    Element info = only(doc.getDocumentElement(), "infNFe");
    Element protocol = only(doc.getDocumentElement(), "infProt");
    Element ide = child(info, "ide"), issuer = child(info, "emit"), address = child(issuer, "enderEmit");
    String status = text(protocol, "cStat");
    if (!Set.of("100", "150").contains(status))
      throw new CupomException(422, "CUPOM_INVALIDO", "O documento não possui autorização de uso válida. Nenhum dado foi importado.");
    if (!info.getAttribute("Id").equals("NFe" + qr.chave())
        || !text(protocol, "chNFe").equals(qr.chave()) || !text(protocol, "nProt").matches("[0-9]{15}")
        || !text(ide, "mod").equals("65") || !text(ide, "tpAmb").equals("1")
        || !text(ide, "cUF").equals(qr.estado().codigo())
        || !text(issuer, "CNPJ").equals(qr.chave().substring(6, 20))
        || !text(address, "UF").equals(qr.estado().uf())) throw CupomParser.unsupported();
    var cancellation = doc.getElementsByTagNameNS("http://www.portalfiscal.inf.br/nfe", "tpEvento");
    for (int i = 0; i < cancellation.getLength(); i++) {
      if (cancellation.item(i).getTextContent().trim().matches("110111|110112"))
        throw new CupomException(422, "CUPOM_INVALIDO", "A consulta inclui um evento de cancelamento. Nenhum preço foi importado.");
    }
    var totals = children(info, "total");
    if (totals.size() == 1) {
      var icms = children(totals.get(0), "ICMSTot");
      if (icms.size() == 1) {
        String discount = optional(icms.get(0), "vDesc");
        if (!discount.isEmpty() && decimal(discount).signum() > 0) throw CupomParser.discount();
      }
    }
    List<CupomDados.Item> items = new ArrayList<>();
    for (Element det : children(info, "det")) {
      Element product = child(det, "prod");
      String discount = optional(product, "vDesc");
      if (!discount.isEmpty() && decimal(discount).signum() > 0) throw CupomParser.discount();
      items.add(CupomParser.item(Integer.parseInt(det.getAttribute("nItem")), text(product, "cProd"),
          optional(product, "cEAN"), text(product, "xProd"), text(product, "uCom"),
          decimal(text(product, "qCom")), decimal(text(product, "vUnCom")), decimal(text(product, "vProd"))));
    }
    if (items.isEmpty() || items.size() > 500 || items.stream().map(CupomDados.Item::numero).distinct().count() != items.size())
      throw CupomParser.unsupported();
    String name = text(issuer, "xNome"), street = text(address, "xLgr"), number = text(address, "nro"),
        district = text(address, "xBairro"), city = text(address, "xMun"), zip = optional(address, "CEP");
    if (!zip.isEmpty() && !zip.matches("[0-9]{8}")) throw CupomParser.unsupported();
    return new CupomDados(qr.chave(), text(issuer, "CNPJ"), name, street, number, district, city,
        qr.estado().uf(), zip, CupomParser.emission(text(ide, "dhEmi"), qr, city), List.copyOf(items));
  }

  private static BigDecimal decimal(String value) {
    if (!value.matches("[0-9]+(?:\\.[0-9]+)?")) throw CupomParser.unsupported();
    return new BigDecimal(value);
  }

  private static Element only(Element parent, String tag) {
    NodeList nodes = parent.getElementsByTagNameNS("http://www.portalfiscal.inf.br/nfe", tag);
    if (nodes.getLength() != 1) throw CupomParser.unsupported();
    return (Element) nodes.item(0);
  }

  private static List<Element> children(Element parent, String tag) {
    List<Element> result = new ArrayList<>();
    for (Node n = parent.getFirstChild(); n != null; n = n.getNextSibling()) {
      if (n instanceof Element e && tag.equals(e.getLocalName())
          && "http://www.portalfiscal.inf.br/nfe".equals(e.getNamespaceURI())) result.add(e);
    }
    return result;
  }

  private static Element child(Element parent, String tag) {
    var nodes = children(parent, tag);
    if (nodes.size() != 1) throw CupomParser.unsupported();
    return nodes.get(0);
  }

  private static String optional(Element parent, String tag) {
    var nodes = children(parent, tag);
    if (nodes.size() > 1) throw CupomParser.unsupported();
    return nodes.isEmpty() ? "" : nodes.get(0).getTextContent().trim();
  }

  private static String text(Element parent, String tag) {
    String text = child(parent, tag).getTextContent().trim();
    if (text.isEmpty()) throw CupomParser.unsupported();
    return text;
  }
}
