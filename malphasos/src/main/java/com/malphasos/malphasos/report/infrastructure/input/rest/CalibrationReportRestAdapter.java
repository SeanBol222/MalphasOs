package com.malphasos.malphasos.report.infrastructure.input.rest;

import com.malphasos.malphasos.client.infrastructure.input.security.ReadScopeResolver;
import com.malphasos.malphasos.report.application.ports.input.CalibrationReportServicePort;
import com.malphasos.malphasos.report.application.services.serviceReport.commands.RecordCalibrationConditionsCommand;
import com.malphasos.malphasos.report.application.services.serviceReport.commands.RecordCalibrationParameterCommand;
import com.malphasos.malphasos.report.application.services.serviceReport.commands.RemoveCalibrationStandardCommand;
import com.malphasos.malphasos.report.application.services.serviceReport.commands.UseCalibrationStandardCommand;
import com.malphasos.malphasos.report.infrastructure.input.model.request.RecordCalibrationConditionsRequest;
import com.malphasos.malphasos.report.infrastructure.input.model.request.RecordCalibrationParameterRequest;
import com.malphasos.malphasos.report.infrastructure.input.model.request.UseCalibrationStandardRequest;
import com.malphasos.malphasos.report.infrastructure.input.model.response.CalibrationResponse;
import com.malphasos.malphasos.shared.application.model.ReadScope;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * La calibración de un reporte de servicio (lote 2, 2026-12-10): condiciones ambientales, lecturas por parámetro
 * de la plantilla del tipo y los patrones con que se calibró.
 *
 * <p>Va aparte del adaptador de los reportes, que ya es largo, y cuelga de la misma ruta. Las mismas dos
 * autoridades: consultar es {@code report.read} y todo lo demás {@code report.write}. <b>Cada escritura devuelve la
 * calibración recalculada</b> y no el reporte —salvo quitar un patrón, el único {@code DELETE}, que responde 204 sin
 * cuerpo—: lo que la pantalla necesita después de guardar una lectura es el resultado de ese punto, lo que falta para
 * cerrar y el avance, que son lo que cambió.
 *
 * <p>Cerrar el reporte, retirarlo y todo lo demás siguen en {@code /v1/api/reports}: la calibración no lo cierra,
 * lo cierra {@code PATCH /{id}/finish}, que añade las reglas de completitud de una calibración.
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/v1/api/reports/{id}/calibration")
@Tag(name = "ServiceReportCalibration", description = "Lo que se midio al calibrar un equipo, y lo que se calcula")
public class CalibrationReportRestAdapter {

    private final CalibrationReportServicePort calibrationReportServicePort;
    private final ReadScopeResolver readScopeResolver;

    /** Despues de escribir: la calibracion recalculada. Sin restriccion, que escribir exige {@code report.write}. */
    private CalibrationResponse recalculada(UUID id) {
        return CalibrationResponse.from(calibrationReportServicePort.view(id, ReadScope.unrestricted()));
    }

    @Operation(summary = "La calibracion de un reporte",
            description = "La plantilla del tipo con lo que el reporte registro contra ella y lo que se calcula:"
                    + " error, desviacion, incertidumbre GUM y conformidad de cada punto, mas lo que falta para"
                    + " cerrar. En vivo de la plantilla de hoy si es un borrador; de la que se congelo al cerrar si"
                    + " no. 409 si el reporte no es de una calibracion. Con el mismo alcance que el reporte.")
    @PreAuthorize("hasAuthority('report.read')")
    @GetMapping
    public CalibrationResponse get(@PathVariable UUID id, Authentication autenticacion) {
        return CalibrationResponse.from(
                calibrationReportServicePort.view(id, readScopeResolver.scopeFor(autenticacion)));
    }

    @Operation(summary = "Registrar las condiciones ambientales",
            description = "Temperatura y humedad al comenzar y al terminar, y la presion si se midio; todas juntas,"
                    + " y lo que no llega es lo que no se ha tomado. Con ellas el reporte entra en modo calibracion."
                    + " Las cuatro primeras se exigen para cerrar. 409 si el reporte no admite una calibracion.")
    @PreAuthorize("hasAuthority('report.write')")
    @PatchMapping("/conditions")
    public CalibrationResponse recordConditions(
            @PathVariable UUID id, @Valid @RequestBody RecordCalibrationConditionsRequest request) {

        calibrationReportServicePort.recordConditions(new RecordCalibrationConditionsCommand(
                id, request.temperaturaInicial(), request.temperaturaFinal(), request.humedadInicial(),
                request.humedadFinal(), request.presion()));

        return recalculada(id);
    }

    @Operation(summary = "Registrar la resolucion y las lecturas de un parametro",
            description = "La tabla completa del parametro: sustituye a la anterior. Cada punto tiene que ser de la"
                    + " plantilla, y ninguna lectura puede pasar de las que su prueba declara. Un punto libre (sin"
                    + " valor nominal ni posicion) lleva ademas lo que marco el patron: en la exactitud una lectura,"
                    + " lecturaPatron; en la repetibilidad una en cada toma, lecturasPatron, con la secuencia de la"
                    + " lectura del equipo de esa toma. Ninguna cabe en los demas puntos, y un punto trae al menos"
                    + " una lectura. La resolucion siempre; sin ella responde 400. Sin puntos"
                    + " se borran todas las lecturas del parametro y quedan la resolucion y los patrones. Tambien es"
                    + " como se pone al dia un parametro obsoleto tras un cambio de la plantilla.")
    @PreAuthorize("hasAuthority('report.write')")
    @PatchMapping("/parameters/{idParametro}")
    public CalibrationResponse recordParameter(
            @PathVariable UUID id,
            @PathVariable UUID idParametro,
            @Valid @RequestBody RecordCalibrationParameterRequest request) {

        calibrationReportServicePort.recordParameter(new RecordCalibrationParameterCommand(
                id, idParametro, request.resolucion(),
                // Sin puntos viaja vacía: se borran las lecturas y queda la resolución.
                request.puntos() == null ? List.of() : request.puntos().stream()
                        // Sin lecturas viaja nulo: qué significa que falten lo dice el comando.
                        .map(punto -> new RecordCalibrationParameterCommand.Point(punto.idPunto(),
                                punto.lecturaPatron(),
                                punto.lecturas() == null ? null : punto.lecturas().stream()
                                        .map(l -> new RecordCalibrationParameterCommand.Reading(l.secuencia(), l.valor()))
                                        .toList(),
                                punto.lecturasPatron() == null ? null : punto.lecturasPatron().stream()
                                        .map(l -> new RecordCalibrationParameterCommand.Reading(l.secuencia(), l.valor()))
                                        .toList()))
                        .toList()));

        return recalculada(id);
    }

    @Operation(summary = "Poner un patron en un parametro",
            description = "Copia su ficha y la incertidumbre y el factor k que su certificado declara para la unidad"
                    + " del parametro. Ponerlo otra vez refresca la copia. Tiene que estar activo, ser de los que el"
                    + " catalogo admite para el parametro y declarar su incertidumbre en esa unidad.")
    @PreAuthorize("hasAuthority('report.write')")
    @PostMapping("/parameters/{idParametro}/reference-standards")
    public CalibrationResponse useStandard(
            @PathVariable UUID id,
            @PathVariable UUID idParametro,
            @Valid @RequestBody UseCalibrationStandardRequest request) {

        calibrationReportServicePort.useStandard(
                new UseCalibrationStandardCommand(id, idParametro, request.idEquipoPatron()));

        return recalculada(id);
    }

    @Operation(summary = "Quitar un patron de un parametro",
            description = "Los puntos que lo citaban se quedan sin patron. Quitar uno que no esta no hace nada.")
    @PreAuthorize("hasAuthority('report.write')")
    @DeleteMapping("/parameters/{idParametro}/reference-standards/{idEquipoPatron}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void removeStandard(
            @PathVariable UUID id, @PathVariable UUID idParametro, @PathVariable UUID idEquipoPatron) {

        calibrationReportServicePort.removeStandard(
                new RemoveCalibrationStandardCommand(id, idParametro, idEquipoPatron));
    }
}
