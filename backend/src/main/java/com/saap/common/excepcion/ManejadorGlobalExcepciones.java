package com.saap.common.excepcion;

import com.saap.academico.excepcion.EstadoFinalInvalidoException;
import com.saap.academico.excepcion.EvaluacionNoEncontradaException;
import com.saap.academico.excepcion.MateriaNoEncontradaException;
import com.saap.academico.excepcion.TipoEvaluacionInvalidoException;
import com.saap.academico.excepcion.UnidadNoEncontradaException;
import com.saap.agente.excepcion.AlertaNoEncontradaException;
import com.saap.auth.excepcion.CredencialesInvalidasException;
import com.saap.auth.excepcion.EmailYaRegistradoException;
import com.saap.common.dto.ErrorResponse;
import com.saap.estudio.excepcion.SesionEnCursoException;
import com.saap.estudio.excepcion.SesionNoEncontradaException;
import com.saap.estudio.excepcion.SesionNoModificableException;
import com.saap.estudio.excepcion.SolicitudEstudioInvalidaException;
import com.saap.material.excepcion.AlmacenamientoException;
import com.saap.material.excepcion.ArchivoDemasiadoGrandeException;
import com.saap.material.excepcion.ArchivoNoPermitidoException;
import com.saap.material.excepcion.IndexadoEnCursoException;
import com.saap.material.excepcion.MaterialNoEncontradoException;
import com.saap.material.excepcion.MaterialNoIndexableException;
import com.saap.material.excepcion.SolicitudMaterialInvalidaException;
import com.saap.material.excepcion.UrlInvalidaException;
import com.saap.material.rag.CorpusNoDisponibleException;
import com.saap.metricas.excepcion.PeriodoInvalidoException;
import com.saap.planificacion.excepcion.ActividadNoEncontradaException;
import com.saap.planificacion.excepcion.BloqueNoEncontradoException;
import com.saap.planificacion.excepcion.HoraInvalidaException;
import com.saap.planificacion.excepcion.InformacionInsuficienteException;
import com.saap.planificacion.excepcion.PlanNoEncontradoException;
import com.saap.planificacion.excepcion.SolicitudPlanInvalidaException;
import com.saap.planificacion.excepcion.SuperposicionBloqueException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.List;

// Traduce las excepciones del backend al formato uniforme de error de la
// API: {codigo, mensaje, detalles} (ver CLAUDE.md).
@RestControllerAdvice
public class ManejadorGlobalExcepciones {

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ErrorResponse> datosInvalidos(MethodArgumentNotValidException ex) {
        List<String> detalles = ex.getBindingResult().getFieldErrors().stream()
            .map(FieldError::getDefaultMessage)
            .toList();
        return ResponseEntity.badRequest()
            .body(new ErrorResponse("DATOS_INVALIDOS", "Hay datos invalidos en la solicitud", detalles));
    }

    // El cuerpo JSON no se puede leer: no es JSON, o un campo tiene un formato imposible (por ejemplo una
    // fecha como "manana" o un texto donde va un numero). Sin este manejo Spring respondia 403 sin mensaje.
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ErrorResponse> cuerpoIlegible(HttpMessageNotReadableException ex) {
        return ResponseEntity.badRequest()
            .body(new ErrorResponse("DATOS_INVALIDOS", "El cuerpo de la solicitud no es valido: revisa el formato de las fechas y de los numeros"));
    }

    // Un parametro de la URL con un formato que no se puede leer (por ejemplo, una fecha mal escrita).
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ErrorResponse> parametroInvalido(MethodArgumentTypeMismatchException ex) {
        return ResponseEntity.badRequest()
            .body(new ErrorResponse("DATOS_INVALIDOS", "El valor del parametro '" + ex.getName() + "' no es valido"));
    }

    // ---- CU-08: material de estudio ----

    @ExceptionHandler(MaterialNoEncontradoException.class)
    public ResponseEntity<ErrorResponse> materialNoEncontrado(MaterialNoEncontradoException ex) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
            .body(new ErrorResponse("MATERIAL_NO_ENCONTRADO", ex.getMessage()));
    }

    @ExceptionHandler(SolicitudMaterialInvalidaException.class)
    public ResponseEntity<ErrorResponse> materialInvalido(SolicitudMaterialInvalidaException ex) {
        return ResponseEntity.badRequest()
            .body(new ErrorResponse("MATERIAL_INVALIDO", ex.getMessage()));
    }

    @ExceptionHandler(ArchivoNoPermitidoException.class)
    public ResponseEntity<ErrorResponse> archivoNoPermitido(ArchivoNoPermitidoException ex) {
        return ResponseEntity.badRequest()
            .body(new ErrorResponse("ARCHIVO_NO_PERMITIDO", ex.getMessage()));
    }

    // E1: el archivo supera el maximo configurado (o el tope del servidor, que es bastante mayor).
    @ExceptionHandler({ArchivoDemasiadoGrandeException.class, MaxUploadSizeExceededException.class})
    public ResponseEntity<ErrorResponse> archivoDemasiadoGrande(Exception ex) {
        String mensaje = ex instanceof ArchivoDemasiadoGrandeException
            ? ex.getMessage() : "El archivo supera el tamano maximo que acepta el servidor";
        return ResponseEntity.status(HttpStatus.PAYLOAD_TOO_LARGE)
            .body(new ErrorResponse("ARCHIVO_DEMASIADO_GRANDE", mensaje));
    }

    // E2: la URL no es valida.
    @ExceptionHandler(UrlInvalidaException.class)
    public ResponseEntity<ErrorResponse> urlInvalida(UrlInvalidaException ex) {
        return ResponseEntity.badRequest()
            .body(new ErrorResponse("URL_INVALIDA", ex.getMessage()));
    }

    // Corpus: el material no tiene texto que agregar (video, enlace, Excel, imagen).
    @ExceptionHandler(MaterialNoIndexableException.class)
    public ResponseEntity<ErrorResponse> materialNoIndexable(MaterialNoIndexableException ex) {
        return ResponseEntity.status(HttpStatus.CONFLICT)
            .body(new ErrorResponse("MATERIAL_NO_INDEXABLE", ex.getMessage()));
    }

    // Corpus: ese material ya se esta agregando.
    @ExceptionHandler(IndexadoEnCursoException.class)
    public ResponseEntity<ErrorResponse> indexadoEnCurso(IndexadoEnCursoException ex) {
        return ResponseEntity.status(HttpStatus.CONFLICT)
            .body(new ErrorResponse("INDEXADO_EN_CURSO", ex.getMessage()));
    }

    // La base vectorial (Qdrant) no responde: las operaciones del corpus avisan con un 503.
    @ExceptionHandler(CorpusNoDisponibleException.class)
    public ResponseEntity<ErrorResponse> corpusNoDisponible(CorpusNoDisponibleException ex) {
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
            .body(new ErrorResponse("CORPUS_NO_DISPONIBLE",
                "No se pudo usar la biblioteca del asistente porque la base de datos vectorial (Qdrant) no responde. Verificá que esté levantada (docker compose up -d) y probá de nuevo.",
                java.util.List.of(ex.getMessage())));
    }

    @ExceptionHandler(AlmacenamientoException.class)
    public ResponseEntity<ErrorResponse> almacenamiento(AlmacenamientoException ex) {
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
            .body(new ErrorResponse("ALMACENAMIENTO_FALLIDO", ex.getMessage()));
    }

    @ExceptionHandler(AlertaNoEncontradaException.class)
    public ResponseEntity<ErrorResponse> alertaNoEncontrada(AlertaNoEncontradaException ex) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
            .body(new ErrorResponse("ALERTA_NO_ENCONTRADA", ex.getMessage()));
    }

    @ExceptionHandler(PeriodoInvalidoException.class)
    public ResponseEntity<ErrorResponse> periodoInvalido(PeriodoInvalidoException ex) {
        return ResponseEntity.badRequest()
            .body(new ErrorResponse("PERIODO_INVALIDO", ex.getMessage()));
    }

    @ExceptionHandler(EmailYaRegistradoException.class)
    public ResponseEntity<ErrorResponse> emailYaRegistrado(EmailYaRegistradoException ex) {
        return ResponseEntity.status(HttpStatus.CONFLICT)
            .body(new ErrorResponse("EMAIL_YA_REGISTRADO", ex.getMessage()));
    }

    @ExceptionHandler(CredencialesInvalidasException.class)
    public ResponseEntity<ErrorResponse> credencialesInvalidas(CredencialesInvalidasException ex) {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
            .body(new ErrorResponse("CREDENCIALES_INVALIDAS", ex.getMessage()));
    }

    @ExceptionHandler(MateriaNoEncontradaException.class)
    public ResponseEntity<ErrorResponse> materiaNoEncontrada(MateriaNoEncontradaException ex) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
            .body(new ErrorResponse("MATERIA_NO_ENCONTRADA", ex.getMessage()));
    }

    @ExceptionHandler(UnidadNoEncontradaException.class)
    public ResponseEntity<ErrorResponse> unidadNoEncontrada(UnidadNoEncontradaException ex) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
            .body(new ErrorResponse("UNIDAD_NO_ENCONTRADA", ex.getMessage()));
    }

    @ExceptionHandler(EvaluacionNoEncontradaException.class)
    public ResponseEntity<ErrorResponse> evaluacionNoEncontrada(EvaluacionNoEncontradaException ex) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
            .body(new ErrorResponse("EVALUACION_NO_ENCONTRADA", ex.getMessage()));
    }

    @ExceptionHandler(EstadoFinalInvalidoException.class)
    public ResponseEntity<ErrorResponse> estadoFinalInvalido(EstadoFinalInvalidoException ex) {
        return ResponseEntity.badRequest()
            .body(new ErrorResponse("ESTADO_FINAL_INVALIDO", ex.getMessage()));
    }

    @ExceptionHandler(TipoEvaluacionInvalidoException.class)
    public ResponseEntity<ErrorResponse> tipoEvaluacionInvalido(TipoEvaluacionInvalidoException ex) {
        return ResponseEntity.badRequest()
            .body(new ErrorResponse("TIPO_EVALUACION_INVALIDO", ex.getMessage()));
    }

    @ExceptionHandler(BloqueNoEncontradoException.class)
    public ResponseEntity<ErrorResponse> bloqueNoEncontrado(BloqueNoEncontradoException ex) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
            .body(new ErrorResponse("BLOQUE_NO_ENCONTRADO", ex.getMessage()));
    }

    @ExceptionHandler(SuperposicionBloqueException.class)
    public ResponseEntity<ErrorResponse> superposicionBloque(SuperposicionBloqueException ex) {
        return ResponseEntity.status(HttpStatus.CONFLICT)
            .body(new ErrorResponse("SUPERPOSICION_BLOQUE", ex.getMessage()));
    }

    @ExceptionHandler(HoraInvalidaException.class)
    public ResponseEntity<ErrorResponse> horaInvalida(HoraInvalidaException ex) {
        return ResponseEntity.badRequest()
            .body(new ErrorResponse("HORA_INVALIDA", ex.getMessage()));
    }

    @ExceptionHandler(PlanNoEncontradoException.class)
    public ResponseEntity<ErrorResponse> planNoEncontrado(PlanNoEncontradoException ex) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
            .body(new ErrorResponse("PLAN_NO_ENCONTRADO", ex.getMessage()));
    }

    @ExceptionHandler(ActividadNoEncontradaException.class)
    public ResponseEntity<ErrorResponse> actividadNoEncontrada(ActividadNoEncontradaException ex) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
            .body(new ErrorResponse("ACTIVIDAD_NO_ENCONTRADA", ex.getMessage()));
    }

    // CU-03 E2: se informa que falta cargar (el frontend redirige a CU-02).
    @ExceptionHandler(InformacionInsuficienteException.class)
    public ResponseEntity<ErrorResponse> informacionInsuficiente(InformacionInsuficienteException ex) {
        return ResponseEntity.badRequest()
            .body(new ErrorResponse("INFORMACION_INSUFICIENTE", ex.getMessage()));
    }

    @ExceptionHandler(SolicitudPlanInvalidaException.class)
    public ResponseEntity<ErrorResponse> solicitudPlanInvalida(SolicitudPlanInvalidaException ex) {
        return ResponseEntity.badRequest()
            .body(new ErrorResponse("SOLICITUD_INVALIDA", ex.getMessage()));
    }

    @ExceptionHandler(SesionNoEncontradaException.class)
    public ResponseEntity<ErrorResponse> sesionNoEncontrada(SesionNoEncontradaException ex) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
            .body(new ErrorResponse("SESION_NO_ENCONTRADA", ex.getMessage()));
    }

    @ExceptionHandler(SesionEnCursoException.class)
    public ResponseEntity<ErrorResponse> sesionEnCurso(SesionEnCursoException ex) {
        return ResponseEntity.status(HttpStatus.CONFLICT)
            .body(new ErrorResponse("SESION_EN_CURSO", ex.getMessage()));
    }

    @ExceptionHandler(SesionNoModificableException.class)
    public ResponseEntity<ErrorResponse> sesionNoModificable(SesionNoModificableException ex) {
        return ResponseEntity.status(HttpStatus.CONFLICT)
            .body(new ErrorResponse("SESION_NO_MODIFICABLE", ex.getMessage()));
    }

    @ExceptionHandler(SolicitudEstudioInvalidaException.class)
    public ResponseEntity<ErrorResponse> solicitudEstudioInvalida(SolicitudEstudioInvalidaException ex) {
        return ResponseEntity.badRequest()
            .body(new ErrorResponse("SOLICITUD_INVALIDA", ex.getMessage()));
    }

    // Dos modificaciones simultaneas del mismo plan: la segunda parte de una version vieja (bloqueo optimista).
    @ExceptionHandler(ObjectOptimisticLockingFailureException.class)
    public ResponseEntity<ErrorResponse> conflictoDeVersion(ObjectOptimisticLockingFailureException ex) {
        return ResponseEntity.status(HttpStatus.CONFLICT)
            .body(new ErrorResponse("PLAN_MODIFICADO", "El plan cambió mientras lo modificabas; recargá e intentá de nuevo."));
    }

    // Por ejemplo, borrar una materia que ya esta en un plan de estudio. Si lo que choco es el indice
    // de "un solo plan activo por usuario" (dos confirmar simultaneos), el mensaje es otro.
    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ErrorResponse> datosEnUso(DataIntegrityViolationException ex) {
        String causa = ex.getMostSpecificCause().getMessage();
        if (causa != null && causa.contains("uq_plan_activo_por_usuario")) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(new ErrorResponse("PLAN_ACTIVO_EXISTENTE", "Ya hay un plan activo (otra confirmación se completó antes); recargá e intentá de nuevo."));
        }
        return ResponseEntity.status(HttpStatus.CONFLICT)
            .body(new ErrorResponse("DATOS_EN_USO",
                "No se puede completar la operacion porque esos datos estan en uso (por ejemplo, en un plan de estudio). Archivalos en lugar de eliminarlos."));
    }
}
