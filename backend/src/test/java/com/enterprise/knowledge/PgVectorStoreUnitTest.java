package com.enterprise.knowledge;

import com.enterprise.knowledge.domain.entity.DocumentChunk;
import com.enterprise.knowledge.domain.enums.DocumentAccessLevel;
import com.enterprise.knowledge.rag.JdbcCosineVectorStore;
import com.enterprise.knowledge.rag.PgVectorStore;
import com.enterprise.knowledge.rag.VectorStore;
import com.enterprise.knowledge.repository.DocumentChunkRepository;
import com.enterprise.knowledge.repository.projection.ChunkLexicalProjection;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mockito;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class PgVectorStoreUnitTest {

    @Test
    @SuppressWarnings("unchecked")
    void indexChunksFlushesInsertInBatchesBeforeRunningPgVectorBatchUpdates() {
        DocumentChunkRepository chunkRepo = mock(DocumentChunkRepository.class);
        JdbcTemplate jdbcTemplate = mock(JdbcTemplate.class);
        JdbcCosineVectorStore fallback = new JdbcCosineVectorStore(chunkRepo);
        PgVectorStore pgStore = new PgVectorStore(jdbcTemplate, chunkRepo, fallback);

        UUID workspaceId = UUID.randomUUID();
        List<DocumentChunk> chunks = new ArrayList<>();
        List<double[]> embeddings = new ArrayList<>();
        for (int i = 0; i < 250; i++) {
            DocumentChunk chunk = new DocumentChunk();
            chunk.setId(UUID.randomUUID());
            chunk.setWorkspaceId(workspaceId);
            chunk.setContent("Chunk #" + i);
            chunks.add(chunk);
            embeddings.add(new double[]{0.5, 0.5});
        }

        when(chunkRepo.saveAllAndFlush(anyList())).thenAnswer(inv -> inv.getArgument(0));
        when(jdbcTemplate.batchUpdate(anyString(), anyList())).thenAnswer(inv -> {
            List<Object[]> args = inv.getArgument(1);
            int[] res = new int[args.size()];
            Arrays.fill(res, 1);
            return res;
        });

        pgStore.indexChunks(chunks, embeddings);

        // Verify Hibernate INSERTs are flushed in batches of 100 (100+100+50) BEFORE pgvector batchUpdate runs (100+100+50)!
        InOrder inOrder = Mockito.inOrder(chunkRepo, jdbcTemplate);
        inOrder.verify(chunkRepo, times(3)).saveAllAndFlush(anyList());

        ArgumentCaptor<List<Object[]>> batchCaptor = ArgumentCaptor.forClass(List.class);
        inOrder.verify(jdbcTemplate, times(3)).batchUpdate(
                contains("UPDATE document_chunks SET embedding_vector = CAST(? AS vector)"),
                batchCaptor.capture()
        );
        assertThat(batchCaptor.getAllValues()).extracting(List::size).containsExactly(100, 100, 50);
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

    @Test
    @SuppressWarnings("unchecked")
    void searchSimilarHydratesLightweightProjectionsWithoutLoadingEmbeddingJson() {
        DocumentChunkRepository chunkRepo = mock(DocumentChunkRepository.class);
        JdbcTemplate jdbcTemplate = mock(JdbcTemplate.class);
        JdbcCosineVectorStore fallback = new JdbcCosineVectorStore(chunkRepo);
        PgVectorStore pgStore = new PgVectorStore(jdbcTemplate, chunkRepo, fallback);

        UUID wsId = UUID.randomUUID();
        UUID docId = UUID.randomUUID();
        UUID chunkId = UUID.randomUUID();

        when(jdbcTemplate.query(anyString(), any(RowMapper.class), any(Object[].class)))
                .thenReturn(List.of(Map.entry(chunkId, 0.91)));

        ChunkLexicalProjection proj = new ChunkLexicalProjection(
                chunkId, wsId, "GitLab Inc.", docId, "[GitLab] Travel Policy", "gitlab-travel.md",
                DocumentAccessLevel.ALL_EMPLOYEES, "TRAVEL", 1, "Expenses", 0, 0,
                "GitLab reimburses reasonable hotel and meal travel expenses.", 14
        );
        when(chunkRepo.findChunkProjectionsByIds(eq(wsId), eq(List.of(chunkId))))
                .thenReturn(List.of(proj));

        List<VectorStore.ScoredChunk> hits = pgStore.searchSimilar(
                wsId, Set.of(DocumentAccessLevel.ALL_EMPLOYEES), null, new double[]{0.5, 0.5}, 5);

        assertThat(hits).hasSize(1);
        assertThat(hits.get(0).chunkId()).isEqualTo(chunkId);
        assertThat(hits.get(0).chunk().documentTitle()).isEqualTo("[GitLab] Travel Policy");
        assertThat(hits.get(0).similarity()).isEqualTo(0.91);
        verify(chunkRepo).findChunkProjectionsByIds(eq(wsId), eq(List.of(chunkId)));
        verify(chunkRepo, never()).findAllById(any());
    }
}
