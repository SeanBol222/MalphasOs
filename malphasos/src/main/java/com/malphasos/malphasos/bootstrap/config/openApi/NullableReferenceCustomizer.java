package com.malphasos.malphasos.bootstrap.config.openApi;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.media.JsonSchema;
import io.swagger.v3.oas.models.media.Schema;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springdoc.core.customizers.GlobalOpenApiCustomizer;
import org.springframework.stereotype.Component;

/**
 * Una propiedad que apunta a otro esquema y puede ser nula, dicha como la lee quien genera los tipos del frontend.
 *
 * <p>El contrato es OpenAPI 3.1, donde {@code nullable} ya no existe: lo nulo es un tipo más. Para un texto basta
 * {@code @Schema(types = {"string", "null"})}, pero en una propiedad que es otro esquema springdoc deja el tipo al lado
 * del {@code $ref}, y openapi-typescript lee el {@code $ref} e ignora lo demás: la propiedad salía como si nunca
 * fuera nula. Aquí se reescribe a {@code oneOf: [{$ref}, {type: null}]}, que sí se lee como {@code X | null}.
 *
 * <p>Se marca igual que un texto, con {@code @Schema(types = {"object", "null"})} sobre la propiedad, y solo se toca
 * lo que lleva esa marca: un {@code $ref} con {@code null} entre sus tipos.
 */
@Component
public class NullableReferenceCustomizer implements GlobalOpenApiCustomizer {

    @Override
    @SuppressWarnings({"rawtypes", "unchecked"})
    public void customise(OpenAPI openApi) {
        if (openApi.getComponents() == null || openApi.getComponents().getSchemas() == null) {
            return;
        }

        for (Schema esquema : openApi.getComponents().getSchemas().values()) {
            Map<String, Schema> propiedades = esquema.getProperties();
            if (propiedades == null) {
                continue;
            }

            propiedades.replaceAll((nombre, propiedad) -> esReferenciaNula(propiedad) ? comoOneOf(propiedad) : propiedad);
        }
    }

    @SuppressWarnings("rawtypes")
    private static boolean esReferenciaNula(Schema propiedad) {
        return propiedad.get$ref() != null && propiedad.getTypes() != null && propiedad.getTypes().contains("null");
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static Schema comoOneOf(Schema propiedad) {
        Schema referencia = new JsonSchema().$ref(propiedad.get$ref());
        Schema nulo = new JsonSchema().types(Set.of("null"));

        return new JsonSchema().description(propiedad.getDescription()).oneOf(List.of(referencia, nulo));
    }
}
