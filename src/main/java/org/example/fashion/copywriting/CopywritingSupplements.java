package org.example.fashion.copywriting;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.web.server.ResponseStatusException;

import java.util.HashMap;
import java.util.Map;

import static org.springframework.http.HttpStatus.CONFLICT;

@Repository
@RequiredArgsConstructor
class CopywritingSupplements {
    private final JdbcTemplate db;

    record Supplement(String facts, String source) {}

    // Older development databases can still run the original workflow before the optional script is applied.
    boolean available() {
        return Boolean.TRUE.equals(db.execute((ConnectionCallback<Boolean>) connection -> {
            try (var result = connection.getMetaData().getTables(connection.getCatalog(), connection.getSchema(),
                    "copywriting_supplement", null)) {
                while (result.next()) {
                    if ("copywriting_supplement".equalsIgnoreCase(result.getString("TABLE_NAME"))) return true;
                }
                return false;
            }
        }));
    }

    Map<Long, Supplement> forBatch(long batch) {
        return db.query("""
                SELECT s.row_id, s.facts, s.source_ref FROM copywriting_supplement s
                JOIN copywriting_row r ON r.id = s.row_id WHERE r.batch_id = ?
                """, rs -> {
            Map<Long, Supplement> result = new HashMap<>();
            while (rs.next()) result.put(rs.getLong(1), new Supplement(rs.getString(2), rs.getString(3)));
            return result;
        }, batch);
    }

    String evidence(long id, String original) {
        if (!available()) return original;
        var facts = db.query("SELECT facts FROM copywriting_supplement WHERE row_id = ?",
                (rs, index) -> rs.getString(1), id);
        return facts.isEmpty() ? original : original + "；客户补充：" + facts.getFirst();
    }

    void add(long id, String facts, String source) {
        if (!available()) throw new ResponseStatusException(CONFLICT, "请先执行文案补充资料的数据库脚本");
        int changed = db.update("UPDATE copywriting_supplement SET facts = ?, source_ref = ?, created_at = CURRENT_TIMESTAMP WHERE row_id = ?",
                facts, source, id);
        if (changed == 0) {
            db.update("INSERT INTO copywriting_supplement (row_id, facts, source_ref) VALUES (?, ?, ?)", id, facts, source);
        }
    }
}
