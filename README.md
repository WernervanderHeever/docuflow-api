# DocuFlow API

Turn unstructured documents into structured, validated JSON through one REST API.

A Spring Boot **modular monolith** (Java 21, PostgreSQL). **Document-to-JSON** is the main product. PDF conversion, OCR, extraction and validation are reusable capabilities underneath it. Multi-tenancy, API keys, usage metering and document isolation are part of the foundation, not added later.

## Quick start

```bash
cp .env.example .env          # then fill in real secrets (see comments in the file)
docker compose up --build     # Postgres + API with Tesseract and LibreOffice
open http://localhost:8080/swagger-ui.html
```

Without Docker you need JDK 21, Maven, PostgreSQL 16, `tesseract` and `soffice` (LibreOffice) on the PATH:

```bash
createdb docuflow                 # user/password default to docuflow/docuflow (see application.yml)
mvn spring-boot:run
```

## Try it

```bash
# 1. Create an account (returns your API key once; store it)
curl -s localhost:8080/api/v1/customers/register -H 'Content-Type: application/json' \
  -d '{"name":"Acme Dev","email":"dev@acme.example"}'
export KEY=df_live_...

# 2. Upload + parse in one call, with an inline schema
curl -s localhost:8080/api/v1/documents/parse -H "Authorization: Bearer $KEY" \
  -F file=@samples/invoice-scan.jpg \
  -F 'options={"document_type":"invoice","extraction_schema":{"invoice_number":"string","invoice_date":"date","supplier_name":"string","total_amount":{"type":"decimal","required":true},"currency":"currency"}};type=application/json'
# -> 202 {"id":"<job>","status":"QUEUED","status_url":"/api/v1/jobs/<job>", ...}

# 3. Poll, then fetch the result
curl -s localhost:8080/api/v1/jobs/<job> -H "Authorization: Bearer $KEY"
curl -s localhost:8080/api/v1/jobs/<job>/result -H "Authorization: Bearer $KEY"
```

Result (abridged):

```json
{
  "document_id": "…",
  "status": "completed",
  "document_type": "invoice",
  "classification": { "detected_type": "invoice", "confidence": 0.91 },
  "data": {
    "invoice_number": "INV-2026-001",
    "invoice_date": "2026-12-01",
    "supplier_name": "Example Supplies (Pty) Ltd",
    "total_amount": 12500.00,
    "currency": "ZAR"
  },
  "validation": { "valid": true, "errors": [], "warnings": [],
                  "checks_performed": ["SYNTACTIC","MATHEMATICAL","CONSISTENCY"],
                  "external_verification": "not_performed" },
  "fields": { "invoice_number": { "confidence": 0.9, "method": "label", "source": "… Invoice Number: INV-2026-001", "page": 1 } },
  "metadata": { "pages": 1, "text_source": "ocr", "ocr_confidence": 0.958, "processing_time_ms": 520 }
}
```

Leave out `extraction_schema` and the built-in invoice schema is used. It also extracts line items and checks *subtotal + VAT = total*, *line items = subtotal* and *invoice date ≤ due date*. Every module's endpoints are documented in Swagger UI.

## Architecture

```
com.docuflow
├── shared       errors (RFC 9457), correlation IDs, OpenAPI config        [open module]
├── tenant       customers, API keys (HMAC-hashed), auth filter, CurrentTenant
├── storage      upload validation, AES-256-GCM at rest, signed expiring links, retention purge
├── jobs         Postgres-backed job queue, workers, retries, JobHandler SPI
├── conversion   PDFBox operations + LibreOffice (Office/HTML → PDF)
├── ocr          text layer or Tesseract OCR, per page, with confidence + bounding boxes
├── schema       schema model/parser, saved & versioned schemas, built-in schemas
├── extraction   classifier, rule-based extraction engine, key/value fallback
├── validation   field + cross-field rules, format checks, standalone endpoint
├── parsing      Document-to-JSON pipeline (composes everything above)
└── metering     usage records per completed job, monthly plan quotas
```

**Boundaries are enforced, not just suggested.** Each module's public API is the types in its base package; everything under `internal` is private. `ModularityTests` (Spring Modulith) fails the build on a boundary violation or a dependency cycle, and writes PlantUML diagrams to `target/spring-modulith-docs`. To split a module out into its own service later, you only replace its base-package interfaces with remote clients.

**Engines are plain Java.** The schema parser, extraction engine, classifier, validation engine, API-key codec, cipher, URL signer, file-type detector and Tesseract adapter have no Spring imports. Spring classes only wire them up. They are easy to test, and you can swap any of them (`OcrEngine`, `ExtractionEngine`, `BlobStore`, `MalwareScanner`) by declaring another bean.

**Processing.** Heavy work never runs on request threads. Submitting returns `202` with a job. Workers claim jobs with an atomic conditional `UPDATE`, so it is safe to run several nodes, with exponential-backoff retries and stale-lock recovery. The queue lives in Postgres to keep the MVP to one piece of infrastructure. Moving to RabbitMQ later only replaces `JobWorker`.

**Text extraction.** Digital PDF pages use their embedded text layer, which is exact and fast. Scanned pages are rendered at 300 DPI and OCR'd. DOCX/XLSX/PPTX/HTML are converted to PDF first. A mixed PDF is handled page by page.

**Extraction.** Labels (aliases plus the humanised field name) are matched per visual row. Overlapping labels go to the most specific one, so *"VAT Number"* never feeds the VAT amount and *"Sub Total"* never feeds the total. Typed parsers handle `12,500.00`, `12.500,00`, `R 12 500,00`, `(45.00)` and many date layouts. Dates are read day-first unless that reading is impossible, and ambiguous dates get lower confidence. Tables are read from a header row. Every value carries evidence (source text, method, confidence), and anything below 0.6 confidence produces a `LOW_CONFIDENCE` warning.

## API surface

| Area | Endpoints |
|---|---|
| Account | `POST /customers/register` · `GET/POST /api-keys` · `POST /api-keys/{id}/rotate` · `DELETE /api-keys/{id}` |
| Documents | `POST /documents` · `GET /documents[/{id}]` · `GET /documents/{id}/content` · `DELETE /documents/{id}` · `GET /files/{id}?expires&signature` |
| Document-to-JSON | `POST /documents/parse` (multipart upload, or JSON with `document_id`) |
| Schemas | `POST/GET /schemas` · `GET /schemas/{id}` · `GET /schemas/built-in[/{type}]` |
| OCR | `POST /ocr/extract` |
| PDF | `POST /pdf/{convert, merge, split, extract-pages, rotate, compress, images, from-images, watermark, metadata, remove-metadata, protect}` |
| Validation | `POST /validation/fields` · `POST /validation/invoice` |
| Jobs & usage | `GET /jobs[/{id}]` · `GET /jobs/{id}/result` · `GET /usage` |

All paths are under `/api/v1`. The OpenAPI document is at `/v3/api-docs`.

## Security notes

- **API keys.** Stored as HMAC-SHA256 with a server-side pepper. The plaintext is shown once. Keys are looked up by an indexed prefix and compared in constant time.
- **Tenant isolation.** Every repository lookup is keyed by `(id, customer_id)`, so another tenant's ID returns 404, not 403. `ApiFlowIT` tests this.
- **Uploads are untrusted.** The file type comes from magic bytes, not from the client. An extension that doesn't match the content is rejected. Zip entries are inspected without being decompressed. Tesseract and LibreOffice run as separate processes with timeouts.
- **At rest.** AES-256-GCM per blob, with the storage key bound as associated data. PDF passwords in job parameters are encrypted before they reach the database.
- **Download links.** HMAC-signed and expiring (15 minutes by default).
- **Retention.** Documents expire after 24 hours by default (`docuflow.storage.default-retention`) and are then purged.

## Configuration

Everything is in `application.yml` and can be overridden with environment variables. The values to set before production are `DOCUFLOW_STORAGE_KEY`, `DOCUFLOW_API_KEY_PEPPER` and `DOCUFLOW_URL_SIGNING_SECRET`. The checked-in defaults are for local development only. Plan quotas live under `docuflow.metering.monthly-quota`. A unit is one processed page.

## Tests

```bash
mvn verify      # unit tests + ModularityTests (surefire), ApiFlowIT end-to-end (failsafe, needs Docker)
```

`ApiFlowIT` starts Postgres through Testcontainers. To use an existing database instead, set `DOCUFLOW_TEST_DB_URL`, `DOCUFLOW_TEST_DB_USER` and `DOCUFLOW_TEST_DB_PASSWORD`.

## Not built yet (next steps)

- **Webhooks** for job completion. `JobCompletedEvent` is already the hook point.
- **Billing integration.** `usage_records` is ready to feed Stripe metered billing.
- **Per-key rate limiting** (e.g. Bucket4j) and **idempotency keys** on submit endpoints.
- **S3 `BlobStore`**, a **ClamAV `MalwareScanner`** (the default scanner only logs a warning), and KMS envelope encryption.
- **PDF → DOCX/XLSX/PPTX.** It is rejected with a clear error for now.
- **Language auto-detection** for OCR. Callers pass `language` (default `eng`).
- **Specialist extractors** (bank statement transactions, identity documents, medical). The schema system already covers their header fields, and `ExtractionEngine` is the seam for an ML/LLM-backed engine.
