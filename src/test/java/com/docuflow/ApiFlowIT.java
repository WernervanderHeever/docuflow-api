package com.docuflow;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.net.URI;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * End-to-end tests through the HTTP API with real workers and a real Postgres
 * (Testcontainers). Digital PDFs are used so the tests do not need Tesseract;
 * the PDF merge test needs no external tools either.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ApiFlowIT {

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper mapper;

    // ------------------------------------------------------------- helpers

    private String register() throws Exception {
        String email = "dev-" + UUID.randomUUID() + "@example.com";
        JsonNode body = json(mvc.perform(post("/api/v1/customers/register").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Test Co\",\"email\":\"" + email + "\"}"))
                .andExpect(status().isCreated()).andReturn());
        String key = body.at("/credentials/api_key").asText();
        assertTrue(key.startsWith("df_live_"));
        return key;
    }

    private String upload(String key, String filename, byte[] content) throws Exception {
        MvcResult r = mvc.perform(multipart("/api/v1/documents").file(new MockMultipartFile("file", filename, "application/octet-stream", content))
                        .header("Authorization", "Bearer " + key))
                .andExpect(status().isCreated()).andReturn();
        return json(r).get("id").asText();
    }

    private JsonNode awaitJob(String key, String jobId) throws Exception {
        long deadline = System.currentTimeMillis() + 60_000;
        while (System.currentTimeMillis() < deadline) {
            JsonNode job = json(mvc.perform(get("/api/v1/jobs/" + jobId).header("Authorization", "Bearer " + key))
                    .andExpect(status().isOk()).andReturn());
            String status = job.get("status").asText();
            if (status.equals("COMPLETED") || status.equals("FAILED")) return job;
            Thread.sleep(200);
        }
        fail("Job " + jobId + " did not finish in time");
        return null;
    }

    private JsonNode result(String key, String jobId) throws Exception {
        return json(mvc.perform(get("/api/v1/jobs/" + jobId + "/result").header("Authorization", "Bearer " + key))
                .andExpect(status().isOk()).andReturn());
    }

    private JsonNode json(MvcResult r) throws Exception {
        return mapper.readTree(r.getResponse().getContentAsString());
    }

    // --------------------------------------------------------------- tests

    @Test
    void rejectsMissingAndRevokedKeysWithProblemJson() throws Exception {
        mvc.perform(get("/api/v1/jobs")).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
        mvc.perform(get("/api/v1/jobs").header("Authorization", "Bearer df_live_notarealkey000_" + "x".repeat(40)))
                .andExpect(status().isUnauthorized());

        String key = register();
        String keyId = json(mvc.perform(get("/api/v1/api-keys").header("Authorization", "Bearer " + key))
                .andExpect(status().isOk()).andReturn()).get(0).get("id").asText();
        mvc.perform(delete("/api/v1/api-keys/" + keyId).header("Authorization", "Bearer " + key)).andExpect(status().isOk());
        mvc.perform(get("/api/v1/jobs").header("Authorization", "Bearer " + key)).andExpect(status().isUnauthorized());
    }

    @Test
    void parsesInvoiceToValidatedJsonWithInlineSchema() throws Exception {
        String key = register();
        String options = """
                {"document_type": "invoice",
                 "extraction_schema": {
                   "invoice_number": "string", "invoice_date": "date", "supplier_name": "string",
                   "total_amount": {"type": "decimal", "required": true}, "currency": "currency"}}""";
        MvcResult submitted = mvc.perform(multipart("/api/v1/documents/parse")
                        .file(new MockMultipartFile("file", "invoice.pdf", "application/pdf", TestDocuments.invoicePdf()))
                        .file(new MockMultipartFile("options", "", "application/json", options.getBytes()))
                        .header("Authorization", "Bearer " + key))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.status").value("QUEUED"))
                .andReturn();
        String jobId = json(submitted).get("id").asText();

        JsonNode job = awaitJob(key, jobId);
        assertEquals("COMPLETED", job.get("status").asText(), job.toString());
        assertEquals(1, job.get("billable_units").asInt());

        JsonNode r = result(key, jobId);
        assertEquals("invoice", r.get("document_type").asText());
        assertEquals("INV-2026-001", r.at("/data/invoice_number").asText());
        assertEquals("2026-12-01", r.at("/data/invoice_date").asText());
        assertEquals("Example Supplies (Pty) Ltd", r.at("/data/supplier_name").asText());
        assertEquals(0, r.at("/data/total_amount").decimalValue().compareTo(new java.math.BigDecimal("12500.00")));
        assertEquals("ZAR", r.at("/data/currency").asText());
        assertTrue(r.at("/validation/valid").asBoolean(), r.get("validation").toString());
        assertEquals("text_layer", r.at("/metadata/text_source").asText());
        assertTrue(r.at("/fields/invoice_number/confidence").asDouble() > 0.9);
    }

    @Test
    void builtInInvoiceSchemaRunsArithmeticChecks() throws Exception {
        String key = register();
        String docId = upload(key, "invoice.pdf", TestDocuments.invoicePdf());
        String jobId = json(mvc.perform(post("/api/v1/documents/parse").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"document_id\":\"" + docId + "\"}").header("Authorization", "Bearer " + key))
                .andExpect(status().isAccepted()).andReturn()).get("id").asText();
        awaitJob(key, jobId);
        JsonNode r = result(key, jobId);
        assertEquals("invoice", r.at("/classification/detected_type").asText());
        assertEquals("built_in", r.at("/metadata/schema/source").asText());
        assertEquals(3, r.at("/data/line_items").size());
        assertTrue(r.at("/validation/valid").asBoolean(), r.get("validation").toString());
        assertEquals(0, r.at("/validation/skipped_rules").size(), r.get("validation").toString());
    }

    @Test
    void invalidSchemaIsRejectedBeforeAnyWork() throws Exception {
        String key = register();
        String docId = upload(key, "invoice.pdf", TestDocuments.invoicePdf());
        mvc.perform(post("/api/v1/documents/parse").contentType(MediaType.APPLICATION_JSON).header("Authorization", "Bearer " + key)
                        .content("{\"document_id\":\"" + docId + "\",\"extraction_schema\":{\"total\":\"money!\",\"x\":{\"type\":\"string\",\"requried\":true}}}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_SCHEMA"))
                .andExpect(jsonPath("$.errors.length()").value(2));
    }

    @Test
    void tenantsCannotSeeEachOthersData() throws Exception {
        String alice = register();
        String bob = register();
        String docId = upload(alice, "invoice.pdf", TestDocuments.invoicePdf());
        mvc.perform(get("/api/v1/documents/" + docId).header("Authorization", "Bearer " + bob)).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/documents/" + docId + "/content").header("Authorization", "Bearer " + bob)).andExpect(status().isNotFound());
        mvc.perform(post("/api/v1/documents/parse").contentType(MediaType.APPLICATION_JSON).header("Authorization", "Bearer " + bob)
                .content("{\"document_id\":\"" + docId + "\"}")).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/documents/" + docId).header("Authorization", "Bearer " + alice)).andExpect(status().isOk());
    }

    @Test
    void rejectsUnsupportedAndMislabelledUploads() throws Exception {
        String key = register();
        mvc.perform(multipart("/api/v1/documents").file(new MockMultipartFile("file", "tool.exe", "application/pdf", "MZ\u0090\u0000binary".getBytes()))
                        .header("Authorization", "Bearer " + key))
                .andExpect(status().isUnsupportedMediaType()).andExpect(jsonPath("$.code").value("UNSUPPORTED_FILE_TYPE"));
        mvc.perform(multipart("/api/v1/documents").file(new MockMultipartFile("file", "photo.png", "image/png", TestDocuments.simplePdf("hi")))
                        .header("Authorization", "Bearer " + key))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("FILE_TYPE_MISMATCH"));
    }

    @Test
    void mergesPdfsAndServesSignedExpiringDownloads() throws Exception {
        String key = register();
        String a = upload(key, "a.pdf", TestDocuments.simplePdf("Page A"));
        String b = upload(key, "b.pdf", TestDocuments.simplePdf("Page B"));
        String jobId = json(mvc.perform(post("/api/v1/pdf/merge").contentType(MediaType.APPLICATION_JSON).header("Authorization", "Bearer " + key)
                        .content("{\"document_ids\":[\"" + a + "\",\"" + b + "\"]}"))
                .andExpect(status().isAccepted()).andReturn()).get("id").asText();
        assertEquals("COMPLETED", awaitJob(key, jobId).get("status").asText());
        JsonNode output = result(key, jobId).at("/outputs/0");
        assertEquals("PDF", output.get("file_type").asText());

        URI url = URI.create(output.get("download_url").asText());
        String path = url.getPath() + "?" + url.getQuery();
        byte[] merged = mvc.perform(get(path)).andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
        try (var doc = org.apache.pdfbox.Loader.loadPDF(merged)) {
            assertEquals(2, doc.getNumberOfPages());
        }
        mvc.perform(get(path.replace("signature=", "signature=x"))).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("INVALID_OR_EXPIRED_LINK"));
    }

    @Test
    void recordsUsageForCompletedJobs() throws Exception {
        String key = register();
        String docId = upload(key, "invoice.pdf", TestDocuments.invoicePdf());
        String jobId = json(mvc.perform(post("/api/v1/documents/parse").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"document_id\":\"" + docId + "\"}").header("Authorization", "Bearer " + key))
                .andReturn()).get("id").asText();
        awaitJob(key, jobId);
        mvc.perform(get("/api/v1/usage").header("Authorization", "Bearer " + key))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.plan").value("FREE"))
                .andExpect(jsonPath("$.units_used").value(1))
                .andExpect(jsonPath("$.units_remaining").value(99));
    }

    @Test
    void standaloneValidationEndpoint() throws Exception {
        String key = register();
        mvc.perform(post("/api/v1/validation/invoice").contentType(MediaType.APPLICATION_JSON).header("Authorization", "Bearer " + key)
                        .content("{\"data\":{\"invoice_number\":\"A1\",\"invoice_date\":\"2026-01-01\",\"subtotal\":100.00,\"tax_amount\":15.00,\"total_amount\":120.00}}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.valid").value(false))
                .andExpect(jsonPath("$.errors[0].code").value("ARITHMETIC_MISMATCH"))
                .andExpect(jsonPath("$.errors[0].category").value("MATHEMATICAL"));
    }

    @Test
    void openApiDocumentIsPublic() throws Exception {
        mvc.perform(get("/v3/api-docs")).andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['/api/v1/documents/parse']").exists())
                .andExpect(jsonPath("$.components.securitySchemes.apiKey.scheme").value("bearer"));
    }
}
