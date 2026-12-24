package com.praxis.lab.ingest;

import java.util.List;

/** A unit of extracted content, in document order. */
public sealed interface Block permits Block.Paragraph, Block.Table {

	Integer page();

	record Paragraph(String text, Integer page) implements Block {
	}

	/** rows: one entry per table row, already flattened to "label | header | value" lines. */
	record Table(String heading, String units, List<String> rows, Integer page) implements Block {
	}

	/** A block with the section it belongs to and, inside financial statements, the current note. */
	record Labeled(String section, String subsection, Block block) {

		Labeled(String section, Block block) {
			this(section, null, block);
		}

	}

}
