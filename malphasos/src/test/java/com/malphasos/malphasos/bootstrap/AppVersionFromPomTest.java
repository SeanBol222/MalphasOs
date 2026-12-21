package com.malphasos.malphasos.bootstrap;

import static org.assertj.core.api.Assertions.assertThat;

import com.malphasos.malphasos.shared.infrastructure.output.pdf.PoweredByMark;
import java.io.InputStream;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import org.yaml.snakeyaml.Yaml;

/**
 * R4 (2026-12-20): la versión que corre, la que imprime la marca «Powered by MalphasOS» de cada PDF, es la de
 * {@code pom.xml}. {@code application.yaml} dice {@code '@project.version@'} y Maven la sustituye al construir, porque
 * el padre de Spring Boot filtra {@code application*.yaml}. Se lee el {@code application.yaml} ya construido, el de
 * {@code target/classes}: el del classpath de las pruebas es el suyo, que sustituye entero al de producción.
 */
class AppVersionFromPomTest {

    /** {@code target/classes}, donde Maven dejó lo que construyó: el directorio de las clases de producción. */
    private static Path clases() throws URISyntaxException {
        return Path.of(PoweredByMark.class.getProtectionDomain().getCodeSource().getLocation().toURI());
    }

    /** La {@code <version>} del propio proyecto en {@code pom.xml}, no la del padre. */
    private static String versionDelPom(Path pom) throws Exception {
        DocumentBuilderFactory fabrica = DocumentBuilderFactory.newInstance();
        fabrica.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        fabrica.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        Element proyecto = fabrica.newDocumentBuilder().parse(pom.toFile()).getDocumentElement();
        NodeList hijos = proyecto.getChildNodes();
        for (int i = 0; i < hijos.getLength(); i++) {
            Node hijo = hijos.item(i);
            if (hijo.getNodeType() == Node.ELEMENT_NODE && "version".equals(hijo.getNodeName())) {
                return hijo.getTextContent().trim();
            }
        }
        throw new AssertionError("pom.xml no declara la versión del proyecto");
    }

    @SuppressWarnings("unchecked")
    private static Object appVersion(Path yaml) throws Exception {
        try (InputStream entrada = Files.newInputStream(yaml)) {
            Map<String, Object> raiz = new Yaml().load(entrada);
            Map<String, Object> app = (Map<String, Object>) raiz.get("app");

            return app.get("version");
        }
    }

    @Test
    @DisplayName("tras construir, application.yaml dice la versión de pom.xml y no @project.version@, y la marca la acepta")
    void laDelPom() throws Exception {
        Path clases = clases();
        Path yaml = clases.resolve("application.yaml");
        Path pom = clases.getParent().getParent().resolve("pom.xml");
        assertThat(yaml).as("el application.yaml construido").exists();
        assertThat(pom).as("el pom.xml del servidor").exists();

        String delPom = versionDelPom(pom);
        Object construida = appVersion(yaml);

        assertThat(Files.readString(yaml)).doesNotContain("@project.version@");
        assertThat(construida).isEqualTo(delPom);
        assertThat(new PoweredByMark(delPom).version()).isEqualTo(delPom);
    }
}
