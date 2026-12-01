package com.saap.material;

import static org.assertj.core.api.Assertions.assertThat;

import com.saap.material.model.ExtensionesPermitidas;
import com.saap.material.rag.ExtractorTextoDocumentos;
import com.saap.material.rag.ExtractorTextoLocal;
import java.util.List;
import org.junit.jupiter.api.Test;

// Lo que se puede agregar al corpus (ExtensionesPermitidas.esIndexable) tiene que coincidir con lo
// que saben leer los extractores: si no, la interfaz ofreceria un boton que despues responde 409.
class ExtensionesIndexablesTest {

    @Test
    void cadaExtensionIndexableTieneUnExtractorYViceversa() {
        ExtractorTextoLocal local = new ExtractorTextoLocal();
        ExtractorTextoDocumentos documentos = new ExtractorTextoDocumentos();

        List<String> permitidas = List.of("pdf", "doc", "docx", "ppt", "pptx", "xls", "xlsx", "png", "jpg", "jpeg", "gif", "webp", "txt", "md");
        for (String extension : permitidas) {
            boolean algunExtractor = local.soporta(extension) || documentos.soporta(extension);
            assertThat(ExtensionesPermitidas.esIndexable(extension)).as("extension " + extension).isEqualTo(algunExtractor);
        }
    }

    @Test
    void excelEImagenesNoSeIndexan() {
        assertThat(ExtensionesPermitidas.esIndexable("xlsx")).isFalse();
        assertThat(ExtensionesPermitidas.esIndexable("png")).isFalse();
        assertThat(ExtensionesPermitidas.esIndexable("pdf")).isTrue();
    }
}
