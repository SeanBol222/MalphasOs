package com.malphasos.malphasos.bootstrap.config.openApi;

import static org.assertj.core.api.Assertions.assertThat;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.media.JsonSchema;
import io.swagger.v3.oas.models.media.Schema;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Solo una referencia marcada como nula pasa a {@code oneOf}; lo demás se queda como estaba. */
class NullableReferenceCustomizerTest {

    private static final String REF = "#/components/schemas/Otro";

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static Map<String, Schema> customizar(Map<String, Schema> propiedades) {
        Schema esquema = new JsonSchema().properties(new LinkedHashMap<>(propiedades));
        OpenAPI openApi = new OpenAPI().components(new Components().schemas(Map.of("Uno", esquema)));

        new NullableReferenceCustomizer().customise(openApi);

        return openApi.getComponents().getSchemas().get("Uno").getProperties();
    }

    @Test
    @DisplayName("una referencia con null entre sus tipos pasa a oneOf de la referencia y null, con su descripción")
    @SuppressWarnings("rawtypes")
    void referenciaNula() {
        Schema propiedad = new JsonSchema().$ref(REF).types(Set.of("object", "null")).description("Puede faltar");

        Schema resultado = customizar(Map.of("otro", propiedad)).get("otro");

        assertThat(resultado.get$ref()).isNull();
        assertThat(resultado.getDescription()).isEqualTo("Puede faltar");
        assertThat(resultado.getOneOf()).hasSize(2);
        assertThat(((Schema) resultado.getOneOf().get(0)).get$ref()).isEqualTo(REF);
        assertThat(((Schema) resultado.getOneOf().get(1)).getTypes()).containsExactly("null");
    }

    @Test
    @DisplayName("una referencia sin la marca y un texto que puede ser nulo no se tocan")
    @SuppressWarnings("rawtypes")
    void loDemasNoSeToca() {
        Schema referencia = new JsonSchema().$ref(REF);
        Schema texto = new JsonSchema().types(Set.of("string", "null"));

        Map<String, Schema> resultado = customizar(Map.of("otro", referencia, "texto", texto));

        assertThat(resultado.get("otro")).isSameAs(referencia);
        assertThat(resultado.get("texto")).isSameAs(texto);
    }

    @Test
    @DisplayName("sin componentes no hace nada")
    void sinComponentes() {
        OpenAPI vacio = new OpenAPI();

        new NullableReferenceCustomizer().customise(vacio);

        assertThat(vacio.getComponents()).isNull();
    }
}
