package dev.codetrack.notes;

import dev.codetrack.common.ApiExceptionHandler.BadRequestException;
import dev.codetrack.common.ApiExceptionHandler.NotFoundException;
import dev.codetrack.common.ApiPage;
import java.time.Instant;
import java.util.*;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Personal notes (notes / snippets / patterns / mistake journal) and problem collections. Everything is private to its owner. */
@Service
public class NoteService {
    public record NoteRequest(String kind, String title, String bodyMd, String problemSlug, String companySlug, String topicSlug) {}
    public record Note(long id, String kind, String title, String bodyMd, String problemSlug, String problemTitle, String companySlug, String topicSlug, Instant createdAt, Instant updatedAt) {}
    public record Collection(long id, String name, String description, long problemCount, Instant createdAt) {}
    public record Entry(String slug, String title, String difficulty, String status) {}
    public record CollectionDetail(Collection collection, List<Entry> problems) {}
    public record CollectionRequest(String name, String description) {}

    private static final Set<String> KINDS = Set.of("NOTE", "SNIPPET", "PATTERN", "MISTAKE");
    private final JdbcClient db;
    public NoteService(JdbcClient db) { this.db = db; }

    // ------------------------------------------------------------ notes

    private static final String NOTE_SQL = """
        SELECT n.id, n.kind, n.title, n.body_md, p.slug, p.title, c.slug, t.slug, n.created_at, n.updated_at FROM notes n
        LEFT JOIN problems p ON p.id=n.problem_id LEFT JOIN companies c ON c.id=n.company_id LEFT JOIN topics t ON t.id=n.topic_id""";

    private static Note note(java.sql.ResultSet rs, int n) throws java.sql.SQLException {
        return new Note(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6), rs.getString(7), rs.getString(8), rs.getTimestamp(9).toInstant(), rs.getTimestamp(10).toInstant());
    }

    public ApiPage<Note> list(long uid, String q, String kind, String problemSlug, int page, int size) {
        if (kind != null && !KINDS.contains(kind)) throw new BadRequestException("kind must be one of " + KINDS);
        String where = "n.user_id=:uid AND (CAST(:kind AS text) IS NULL OR n.kind=:kind) AND (CAST(:ps AS text) IS NULL OR p.slug=:ps) AND (CAST(:q AS text) IS NULL OR to_tsvector('simple', n.title || ' ' || n.body_md) @@ websearch_to_tsquery('simple', :q))";
        String qq = q == null || q.isBlank() ? null : q.trim();
        long total = db.sql("SELECT count(*) FROM notes n LEFT JOIN problems p ON p.id=n.problem_id WHERE " + where).param("uid", uid).param("kind", kind).param("ps", problemSlug).param("q", qq).query(Long.class).single();
        var items = db.sql(NOTE_SQL + " WHERE " + where + " ORDER BY n.updated_at DESC, n.id DESC LIMIT :s OFFSET :o").param("uid", uid).param("kind", kind).param("ps", problemSlug).param("q", qq).param("s", size).param("o", (long) page * size).query(NoteService::note).list();
        return new ApiPage<>(items, total, page, size);
    }

    @Transactional
    public Note create(long uid, NoteRequest r) {
        validate(r);
        long id = db.sql("INSERT INTO notes(user_id, problem_id, company_id, topic_id, kind, title, body_md) VALUES (?,?,?,?,?,?,?) RETURNING id")
                .param(uid).param(lookup("problems", r.problemSlug())).param(lookup("companies", r.companySlug())).param(lookup("topics", r.topicSlug()))
                .param(r.kind() == null ? "NOTE" : r.kind()).param(r.title().trim()).param(r.bodyMd() == null ? "" : r.bodyMd()).query(Long.class).single();
        return get(uid, id);
    }

    @Transactional
    public Note update(long uid, long id, NoteRequest r) {
        validate(r);
        int n = db.sql("UPDATE notes SET kind=?, title=?, body_md=?, problem_id=?, company_id=?, topic_id=?, updated_at=now() WHERE id=? AND user_id=?")
                .param(r.kind() == null ? "NOTE" : r.kind()).param(r.title().trim()).param(r.bodyMd() == null ? "" : r.bodyMd())
                .param(lookup("problems", r.problemSlug())).param(lookup("companies", r.companySlug())).param(lookup("topics", r.topicSlug())).param(id).param(uid).update();
        if (n == 0) throw new NotFoundException("Note not found");
        return get(uid, id);
    }

    public Note get(long uid, long id) {
        return db.sql(NOTE_SQL + " WHERE n.id=? AND n.user_id=?").param(id).param(uid).query(NoteService::note).optional().orElseThrow(() -> new NotFoundException("Note not found"));
    }

    public void delete(long uid, long id) {
        if (db.sql("DELETE FROM notes WHERE id=? AND user_id=?").param(id).param(uid).update() == 0) throw new NotFoundException("Note not found");
    }

    private void validate(NoteRequest r) {
        if (r.title() == null || r.title().isBlank() || r.title().length() > 200) throw new BadRequestException("title is required (max 200 characters)");
        if (r.bodyMd() != null && r.bodyMd().length() > 20_000) throw new BadRequestException("bodyMd must be at most 20000 characters");
        if (r.kind() != null && !KINDS.contains(r.kind())) throw new BadRequestException("kind must be one of " + KINDS);
    }

    private Long lookup(String table, String slug) {
        if (slug == null || slug.isBlank()) return null;
        return db.sql("SELECT id FROM " + table + " WHERE slug=?").param(slug).query(Long.class).optional().orElseThrow(() -> new NotFoundException("Not found: " + slug));
    }

    // ------------------------------------------------------------ collections

    private static final String COLL_SQL = "SELECT c.id, c.name, c.description, (SELECT count(*) FROM collection_problems cp WHERE cp.collection_id=c.id), c.created_at FROM collections c";
    private static Collection coll(java.sql.ResultSet rs, int n) throws java.sql.SQLException { return new Collection(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getLong(4), rs.getTimestamp(5).toInstant()); }

    public List<Collection> collections(long uid) { return db.sql(COLL_SQL + " WHERE c.user_id=? ORDER BY c.name").param(uid).query(NoteService::coll).list(); }

    /** For the problem page: which of my collections already contain this problem. */
    public List<Long> collectionsContaining(long uid, String slug) {
        return db.sql("SELECT cp.collection_id FROM collection_problems cp JOIN collections c ON c.id=cp.collection_id AND c.user_id=? JOIN problems p ON p.id=cp.problem_id WHERE p.slug=?").param(uid).param(slug).query(Long.class).list();
    }

    @Transactional
    public Collection createCollection(long uid, CollectionRequest r) {
        check(r);
        long id = db.sql("INSERT INTO collections(user_id, name, description) VALUES (?,?,?) RETURNING id").param(uid).param(r.name().trim()).param(r.description()).query(Long.class).single();   // duplicate name -> 409
        return db.sql(COLL_SQL + " WHERE c.id=?").param(id).query(NoteService::coll).single();
    }

    @Transactional
    public Collection updateCollection(long uid, long id, CollectionRequest r) {
        check(r);
        if (db.sql("UPDATE collections SET name=?, description=? WHERE id=? AND user_id=?").param(r.name().trim()).param(r.description()).param(id).param(uid).update() == 0) throw new NotFoundException("Collection not found");
        return db.sql(COLL_SQL + " WHERE c.id=?").param(id).query(NoteService::coll).single();
    }

    private void check(CollectionRequest r) {
        if (r.name() == null || r.name().isBlank() || r.name().length() > 120) throw new BadRequestException("name is required (max 120 characters)");
        if (r.description() != null && r.description().length() > 500) throw new BadRequestException("description must be at most 500 characters");
    }

    public CollectionDetail collection(long uid, long id) {
        Collection c = db.sql(COLL_SQL + " WHERE c.id=? AND c.user_id=?").param(id).param(uid).query(NoteService::coll).optional().orElseThrow(() -> new NotFoundException("Collection not found"));
        var problems = db.sql("SELECT p.slug, p.title, p.difficulty, coalesce(u.status,'NOT_STARTED') FROM collection_problems cp JOIN problems p ON p.id=cp.problem_id LEFT JOIN user_problem_progress u ON u.problem_id=p.id AND u.user_id=? WHERE cp.collection_id=? ORDER BY cp.position, cp.added_at, p.id")
                .param(uid).param(id).query((rs, n) -> new Entry(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4))).list();
        return new CollectionDetail(c, problems);
    }

    @Transactional
    public CollectionDetail addProblems(long uid, long id, List<String> slugs) {
        collection(uid, id);   // ownership
        if (slugs == null || slugs.isEmpty() || slugs.size() > 200) throw new BadRequestException("Provide 1-200 problem slugs");
        List<String> distinct = slugs.stream().distinct().toList();
        long known = db.sql("SELECT count(*) FROM problems WHERE slug IN (:s)").param("s", distinct).query(Long.class).single();
        if (known != distinct.size()) throw new NotFoundException("One or more problems not found");
        db.sql("INSERT INTO collection_problems(collection_id, problem_id, position) SELECT :c, p.id, (SELECT coalesce(max(position),0) FROM collection_problems WHERE collection_id=:c) + 1 FROM problems p WHERE p.slug IN (:s) ON CONFLICT DO NOTHING")
                .param("c", id).param("s", distinct).update();
        return collection(uid, id);
    }

    @Transactional
    public CollectionDetail removeProblem(long uid, long id, String slug) {
        collection(uid, id);
        db.sql("DELETE FROM collection_problems WHERE collection_id=? AND problem_id=(SELECT id FROM problems WHERE slug=?)").param(id).param(slug).update();
        return collection(uid, id);
    }

    public void deleteCollection(long uid, long id) {
        if (db.sql("DELETE FROM collections WHERE id=? AND user_id=?").param(id).param(uid).update() == 0) throw new NotFoundException("Collection not found");
    }
}
