package br.com.anima.nuPrecin.cupom;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.io.*;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class SefazClientTest {
  @SuppressWarnings("unchecked")
  private HttpResponse<InputStream> response(int status, Map<String,List<String>> headers, byte[] body) {
    HttpResponse<InputStream> response = mock(HttpResponse.class);
    when(response.statusCode()).thenReturn(status);
    when(response.headers()).thenReturn(HttpHeaders.of(headers, (a,b) -> true));
    when(response.body()).thenReturn(new ByteArrayInputStream(body));
    return response;
  }

  @Test
  void followsOnlyValidatedRedirectAndKeepsTheQuery() throws Exception {
    var state = CupomEstados.byCode("35"); var qr = CupomUrl.parse(CupomNacionalTest.qr(state));
    HttpClient client = mock(HttpClient.class);
    var first = response(302, Map.of("location",List.of("/NFCeConsultaPublica/Paginas/ConsultaQRCode.aspx?p=" + qr.chave() + "%7C3%7C1"), "set-cookie",List.of("ASP.NET_SessionId=synthetic; Secure; Path=/")), new byte[0]);
    var second = response(200, Map.of("content-type", List.of("text/html; charset=utf-8")), "conteúdo".getBytes(StandardCharsets.UTF_8));
    when(client.send(any(HttpRequest.class), org.mockito.ArgumentMatchers.<HttpResponse.BodyHandler<InputStream>>any())).thenReturn(first, second);
    assertEquals("conteúdo", new SefazClient(client).fetch(qr));
    var requests = ArgumentCaptor.forClass(HttpRequest.class);
    verify(client,times(2)).send(requests.capture(), org.mockito.ArgumentMatchers.<HttpResponse.BodyHandler<InputStream>>any());
    assertEquals("https", requests.getAllValues().get(1).uri().getScheme());
    assertEquals("p=" + qr.chave() + "|3|1", requests.getAllValues().get(1).uri().getQuery());
    assertTrue(requests.getAllValues().get(1).headers().firstValue("Cookie").orElse("").contains("ASP.NET_SessionId=synthetic"));
  }

  @Test
  void decodesLegacyHtmlCharsetWithoutLosingAccents() throws Exception {
    HttpClient client = mock(HttpClient.class);
    var reply = response(200,Map.of("content-type",List.of("text/html")),
        "<meta charset='windows-1252'>Emissão e descrição".getBytes(java.nio.charset.Charset.forName("windows-1252")));
    when(client.send(any(HttpRequest.class), org.mockito.ArgumentMatchers.<HttpResponse.BodyHandler<InputStream>>any())).thenReturn(reply);
    assertTrue(new SefazClient(client).fetch(CupomUrl.parse(CupomParserTest.qr())).contains("Emissão e descrição"));
  }

  @Test
  void neverRequestsRedirectOutsideTheRegistry() throws Exception {
    HttpClient client = mock(HttpClient.class);
    var redirect = response(302,Map.of("location",List.of("http://localhost/private")),new byte[0]);
    when(client.send(any(HttpRequest.class), org.mockito.ArgumentMatchers.<HttpResponse.BodyHandler<InputStream>>any()))
        .thenReturn(redirect);
    var error = assertThrows(CupomException.class, () -> new SefazClient(client).fetch(CupomUrl.parse(CupomParserTest.qr())));
    assertEquals("REDIRECIONAMENTO_NAO_SUPORTADO", error.code);
    verify(client,times(1)).send(any(HttpRequest.class), org.mockito.ArgumentMatchers.<HttpResponse.BodyHandler<InputStream>>any());
  }

  @Test
  void blocksChallengesUnsupportedMimeAndLargeBodies() throws Exception {
    for (var reply : List.of(response(403,Map.of(),new byte[0]), response(429,Map.of(),new byte[0]),
        response(200,Map.of("content-type",List.of("application/pdf")),new byte[0]),
        response(200,Map.of("content-type",List.of("text/html")),new byte[2_000_001]))) {
      HttpClient client = mock(HttpClient.class);
      when(client.send(any(HttpRequest.class), org.mockito.ArgumentMatchers.<HttpResponse.BodyHandler<InputStream>>any())).thenReturn(reply);
      assertThrows(CupomException.class, () -> new SefazClient(client).fetch(CupomUrl.parse(CupomParserTest.qr())));
    }
  }

  @Test
  void boundsRedirectLoop() throws Exception {
    HttpClient client = mock(HttpClient.class);
    when(client.send(any(HttpRequest.class), org.mockito.ArgumentMatchers.<HttpResponse.BodyHandler<InputStream>>any()))
        .thenAnswer(i -> response(302,Map.of("location",List.of(CupomUrl.parse(CupomParserTest.qr()).uri().toString())),new byte[0]));
    assertThrows(CupomException.class, () -> new SefazClient(client).fetch(CupomUrl.parse(CupomParserTest.qr())));
    verify(client,times(4)).send(any(HttpRequest.class), org.mockito.ArgumentMatchers.<HttpResponse.BodyHandler<InputStream>>any());
  }
}
