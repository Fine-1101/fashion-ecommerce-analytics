package org.example.fashion.material;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import java.io.IOException;
import java.nio.file.*;
import java.util.StringJoiner;

class MaterialFiles {
    static String read(String path) throws IOException {
        var file = Path.of(path);
        if (path.endsWith(".pdf")) {
            try (var pdf = Loader.loadPDF(file.toFile())) {
                var reader = new PDFTextStripper();
                var pages = new StringJoiner("\n");
                for (int i=1; i<=pdf.getNumberOfPages(); i++) {
                    reader.setStartPage(i);
                    reader.setEndPage(i);
                    pages.add("第" + i + "页 " + reader.getText(pdf).replaceAll("\\s+", " "));
                }
                return pages.toString();
            }
        }
        if (path.endsWith(".xlsx")) {
            var lines = new StringJoiner("\n");
            var formatter = new DataFormatter();
            try (var input = Files.newInputStream(file); var book = new XSSFWorkbook(input)) {
                for (var sheet : book) for (var row : sheet) {
                    var cells = new StringJoiner(" | ");
                    for (var cell : row) cells.add(formatter.formatCellValue(cell));
                    lines.add(sheet.getSheetName() + " 第" + (row.getRowNum()+1) + "行 " + cells);
                }
            }
            return lines.toString();
        }
        return Files.readString(file);
    }
}
