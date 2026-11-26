# SysCoreFacturacion v2

Servicio Java 21 + Spring Boot 3 que envía a SUNAT:

| Documento | Cola (Oracle) | Canal SUNAT |
| --- | --- | --- |
| Facturas (01), boletas (03), notas de crédito (07) | `FACTU.ARFAFE` / `ARFAFL` | SOAP `sendBill` |
| Bajas de serie F (RA) | `FACTU.COMUNICACION_BAJA` | SOAP `sendSummary` + `getStatus` |
| Anulación de boletas y NC de serie B (RC, condición 3) | `FACTU.COMUNICACION_BAJA` + `T_RESUMEN_DIARIO` | SOAP `sendSummary` + `getStatus` |
| Guía de remisión remitente (09) | `FACTU.ARFAGE` / `ARFAGL` | API REST GRE |

## 1. Requisitos

- JDK 21 y Maven 3.9 (con acceso a Maven Central para compilar).
- Base de datos con `INSTALAR_SysCoreFacturacion_v2.sql` ejecutado. Al arrancar, v2 comprueba
  que existan las tablas y columnas nuevas; si falta algo no arranca y el log dice qué.
- Certificado digital (.pfx / .p12) y usuario secundario SOL.

## 2. Compilar y probar

```bat
mvn clean package
```

Genera `target\syscore-facturacion.jar` y corre las pruebas (no necesitan Oracle ni SUNAT):
firma de los 5 tipos de XML, nombres de archivo, códigos de respuesta, cliente SOAP contra
un billService simulado y validaciones.

## 3. Variables de entorno (sección 3.11 del documento)

| Variable | Ejemplo |
| --- | --- |
| `SYSCORE_DB_URL` | `jdbc:oracle:thin:@//servidor:1521/servicio` |
| `SYSCORE_DB_USUARIO` | `LLE` |
| `SYSCORE_DB_CLAVE` | clave de LLE |
| `SUNAT_AMBIENTE` | `BETA` o `PROD` |
| `SUNAT_SOL_USUARIO` | RUC + usuario secundario (`20123456789MODDATOS` en beta) |
| `SUNAT_SOL_CLAVE` | clave SOL |
| `SUNAT_CERT_RUTA` | `C:\syscore\cert\empresa.pfx` |
| `SUNAT_CERT_CLAVE` | clave del certificado |
| `SUNAT_GRE_CLIENT_ID` / `SUNAT_GRE_CLIENT_SECRET` | credenciales de la API GRE |
| `SYSCORE_GRE_HABILITADA` | `false` el primer día en producción |
| `SYSCORE_LOGS` | `C:\syscore\logs` |

## 4. Ejecutar

```bat
java -Dfile.encoding=UTF-8 -Duser.timezone=America/Lima -jar target\syscore-facturacion.jar
```

Estado: `http://127.0.0.1:8090/actuator/health` (incluye `plazoSunat`: DOWN si hay documentos
fuera de tiempo).

Como servicio de Windows: carpeta `servicio\` (WinSW), ver `syscore.xml`.

## 5. Prueba en BETA, paso a paso

1. `SUNAT_AMBIENTE=BETA`, usuario `MODDATOS`, certificado de prueba.
2. Arrancar y revisar en el log la línea `Verificacion de arranque correcta`.
3. Emitir una factura en el POS: en 15 s `ARFAFE.PROCE_STATUS` pasa a `E` y el CDR queda en `FACTU.SUNAT_CDR`.
4. Anular una factura con `PR_FACTURA.REG_COMUNI_BAJA`: en 5 min sale el RA y en 1 min más queda `E`.
5. Anular una boleta: igual, por RC.
6. Guía: `PR_GUIA.REGISTRAR_GUIA_REAL` + `PR_GUIA.EMITIR_GUIA`; GreJob la envía y TicketJob trae el CDR y el QR.
7. Cada intento queda en `FACTU.SUNAT_BITACORA`; los XML y ZIP en `RUTA_ARCHIVOS\RUC\AAAA\MM`.

## 6. Estructura

| Paquete | Contenido |
| --- | --- |
| `config` | propiedades, HttpClient, scheduler, verificación de arranque |
| `domain` | records del negocio y estados |
| `repository` | SQL con JdbcTemplate por tabla |
| `ubl` | XML Invoice, CreditNote, VoidedDocuments, SummaryDocuments, DespatchAdvice |
| `firma` | certificado y firma XMLDSig (API del JDK) |
| `sunat` | cliente SOAP billService, API GRE, lectura de CDR, códigos de respuesta |
| `archivo` | nombres, ZIP y guardado en disco |
| `validacion` | reglas antes de enviar |
| `service` | casos de uso (comprobante, anulación, guía, tickets, reproceso, alerta de plazo) |
| `job` | tareas programadas |
| `util` | montos, textos, fechas, hash |
