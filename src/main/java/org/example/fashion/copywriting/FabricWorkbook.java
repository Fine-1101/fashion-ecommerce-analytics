package org.example.fashion.copywriting;

import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.http.HttpStatus;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.List;

final class FabricWorkbook {
    record Fabric(int number, String original) {}

    static List<Fabric> read(MultipartFile file) {
        try (var input = file.getInputStream(); var book = new XSSFWorkbook(input)) {
            Sheet sheet = book.getSheet("Sheet1");
            Row header = sheet == null ? null : sheet.getRow(0);
            var format = new DataFormatter();
            format.setUseCachedValuesForFormulaCells(true);
            int column = -1;
            if (header != null) {
                for (Cell cell : header) {
                    if ("面料特点".equals(format.formatCellValue(cell).strip())) {
                        if (column >= 0) throw bad("“面料特点”列重复，请核对表头");
                        column = cell.getColumnIndex();
                    }
                }
            }
            if (column < 0) throw bad("请提供 Sheet1，第一行须包含“面料特点”列");
            List<Fabric> result = new ArrayList<>();
            for (Row row : sheet) {
                if (row.getRowNum() == 0) continue;
                String value = format.formatCellValue(row.getCell(column));
                if (value.isBlank()) {
                    boolean hasData = false;
                    for (Cell cell : row) {
                        if (!format.formatCellValue(cell).isBlank()) {
                            hasData = true;
                            break;
                        }
                    }
                    if (!hasData) continue;
                }
                result.add(new Fabric(row.getRowNum() + 1, value));
            }
            if (result.isEmpty()) throw bad("Sheet1 没有数据行");
            return result;
        } catch (ResponseStatusException e) {
            throw e;
        } catch (Exception e) {
            throw bad("无法读取 Excel，请上传有效的 .xlsx 文件");
        }
    }

    private static ResponseStatusException bad(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}
