package com.praxis.lab.retrieval;

import java.util.List;

/** The single entry point for retrieval, so the backing store can be swapped (see CLAUDE.md). */
public interface Retriever {

	int MAX_LIMIT = 8;

	/** Best-matching chunks for the query, best first; at most min(limit, {@value #MAX_LIMIT}). */
	List<RetrievedChunk> search(String query, int limit, SearchFilter filter);

	default List<RetrievedChunk> search(String query, int limit) {
		return search(query, limit, SearchFilter.NONE);
	}

}
