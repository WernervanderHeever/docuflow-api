package com.docuflow.conversion.internal;

import com.docuflow.conversion.PdfOperation;
import com.docuflow.shared.ApiException;
import com.docuflow.storage.FileType;

import java.util.List;

/** Checks the number and types of input documents for an operation. */
final class PdfInputs {

    private PdfInputs() {}

    static void check(PdfOperation op, List<FileType> types) {
        if (types.size() < op.minInputs() || types.size() > op.maxInputs()) {
            throw ApiException.badRequest("INVALID_INPUT_COUNT", op.path() + " takes "
                    + (op.minInputs() == op.maxInputs() ? op.minInputs() : op.minInputs() + "-" + op.maxInputs())
                    + " document(s), got " + types.size());
        }
        switch (op) {
            case CONVERT -> {
                FileType t = types.get(0);
                if (t == FileType.PDF) {
                    throw ApiException.badRequest("ALREADY_PDF",
                            "The document is already a PDF. Use /pdf/images to export pages; PDF to Office formats is not yet supported.");
                }
            }
            case IMAGES_TO_PDF -> {
                if (!types.stream().allMatch(FileType::isImage)) {
                    throw ApiException.badRequest("UNSUPPORTED_INPUT_TYPE", "from-images accepts only PNG, JPEG or TIFF documents");
                }
            }
            default -> {
                if (!types.stream().allMatch(t -> t == FileType.PDF)) {
                    throw ApiException.badRequest("UNSUPPORTED_INPUT_TYPE", op.path() + " accepts only PDF documents");
                }
            }
        }
    }
}
