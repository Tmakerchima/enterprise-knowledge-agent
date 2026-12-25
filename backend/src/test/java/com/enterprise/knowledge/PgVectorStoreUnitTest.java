package com.enterprise.knowledge;

import com.enterprise.knowledge.domain.entity.DocumentChunk;
import com.enterprise.knowledge.rag.JdbcCosineVectorStore;
import com.enterprise.knowledge.rag.PgVectorStore;
import com.enterprise.knowledge.repository.DocumentChunkRepository;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.mockito.Mockito;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class PgVectorStoreUnitTest {

    @Test
    void indexChunksFlushesInsertBeforeRunningPgVectorUpdate() {
        DocumentChunkRepository chunkRepo = mock(DocumentChunkRepository.class);
        JdbcTemplate jdbcTemplate = mock(JdbcTemplate.class);
        JdbcCosineVectorStore fallback = new JdbcCosineVectorStore(chunkRepo);
        PgVectorStore pgStore = new PgVectorStore(jdbcTemplate, chunkRepo, fallback);

        DocumentChunk chunk = new DocumentChunk();
        chunk.setId(UUID.randomUUID());
        chunk.setWorkspaceId(UUID.randomUUID());
        chunk.setContent("Test chunk");

        when(chunkRepo.saveAllAndFlush(anyList())).thenReturn(List.of(chunk));
        when(jdbcTemplate.update(anyString(), any(), any(), any())).thenReturn(1);

        pgStore.indexChunks(List.of(chunk), List.of(new double[]{0.5, 0.5}));

        // Verify Hibernate INSERTs are flushed BEFORE native JDBC pgvector UPDATE runs!
        InOrder inOrder = Mockito.inOrder(chunkRepo, jdbcTemplate);
        inOrder.verify(chunkRepo).saveAllAndFlush(anyList());
        inOrder.verify(jdbcTemplate).update(
                contains("UPDATE document_chunks SET embedding_vector = CAST(? AS vector)"),
                eq("[0.5,0.5]"),
                eq(chunk.getId()),
                eq(chunk.getWorkspaceId())
        );
    }

    @Test
    void initializeExtensionAndColumnCreatesExtensionColumnAndRunsIdempotentBackfill() {
        DocumentChunkRepository chunkRepo = mock(DocumentChunkRepository.class);
        JdbcTemplate jdbcTemplate = mock(JdbcTemplate.class);
        JdbcCosineVectorStore fallback = new JdbcCosineVectorStore(chunkRepo);
        PgVectorStore pgStore = new PgVectorStore(jdbcTemplate, chunkRepo, fallback);

        when(jdbcTemplate.update(contains("UPDATE document_chunks SET embedding_vector"))).thenReturn(48);

        pgStore.initializeExtensionAndColumn();

        InOrder inOrder = Mockito.inOrder(jdbcTemplate);
        inOrder.verify(jdbcTemplate).execute("CREATE EXTENSION IF NOT EXISTS vector");
        inOrder.verify(jdbcTemplate).execute("ALTER TABLE document_chunks ADD COLUMN IF NOT EXISTS embedding_vector vector");
        inOrder.verify(jdbcTemplate).update(contains("WHERE embedding_vector IS NULL AND embedding_json IS NOT NULL"));
    }
}
