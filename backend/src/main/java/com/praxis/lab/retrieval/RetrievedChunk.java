package com.praxis.lab.retrieval;

public record RetrievedChunk(
		long chunkId,
		long sourceId,
		Integer registryNo,
		String company,
		String sourceTitle,
		String section,
		/** Provenance line to show above the passage, e.g. "Apple Inc. | 10-K | FY ended ... | in millions". */
		String contextHeader,
		Integer page,
		int chunkNo,
		double score,
		String text,
		/** "figure" if put first as a figure-row chunk for a number question, "all" if every search term matched, "any" if found by the any-term search. */
		String match) {
}
