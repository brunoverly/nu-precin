package br.com.anima.nuPrecin.estabelecimento;

import org.springframework.data.jpa.domain.Specification;
import br.com.anima.nuPrecin.endereco.LocalidadeFiltro;

public class EstabelecimentoSpecification {
    public static Specification<Estabelecimento> temNome(String nome) {
        return (root, query, cb) ->
                nome == null || nome.isBlank() ? null :
                        cb.like(cb.lower(root.get("nome")), "%" + nome.toLowerCase() + "%");
    }

    public static Specification<Estabelecimento> temTipo(String tipo) {
        return (root, query, cb) ->
                tipo == null || tipo.isBlank() ? null :
                        cb.like(cb.lower(root.get("tipo")), "%" + tipo.toLowerCase() + "%");
    }

    public static Specification<Estabelecimento> temUsuario(Long idUsuario) {
        return (root, query, cb) ->
                idUsuario == null ? null : cb.equal(root.get("usuario").get("id"), idUsuario);
    }

    public static Specification<Estabelecimento> localidade(LocalidadeFiltro local) {
        return (root,query,cb) -> {
            if(local==null) return null;
            var endereco=root.join("endereco");
            return cb.and(cb.equal(cb.upper(cb.trim(endereco.<String>get("estado"))),local.uf()),
                cb.equal(cb.function("np_cidade_chave",String.class,endereco.get("cidade")),local.cidade()));
        };
    }

    public static Specification<Estabelecimento> ativo() {
        return (root, query, cb) -> cb.equal(root.get("ativo"), true);
    }
}
