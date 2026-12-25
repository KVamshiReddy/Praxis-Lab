package com.praxis.lab.ingest;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

class ChunkerTest {

	private static String prose(int sentences, String tag) {
		StringBuilder sb = new StringBuilder();
		for (int i = 0; i < sentences; i++) {
			sb.append("Sentence ").append(tag).append(i)
				.append(" explains revenue recognition and segment results in some detail. ");
		}
		return sb.toString().strip();
	}

	@Test
	void proseChunksStayWithinLimitsAndOverlap() {
		List<Block.Labeled> blocks = List.of(
				new Block.Labeled("Item 7 MD&A", new Block.Paragraph(prose(150, "a"), null)),
				new Block.Labeled("Item 7 MD&A", new Block.Paragraph(prose(150, "b"), null)));
		List<Chunker.Chunk> chunks = Chunker.chunk(blocks);

		assertThat(chunks).hasSizeGreaterThan(3);
		for (int i = 0; i < chunks.size(); i++) {
			Chunker.Chunk c = chunks.get(i);
			assertThat(c.tokenEstimate()).isLessThanOrEqualTo(Chunker.MAX_TOKENS);
			assertThat(c.tokenEstimate()).isEqualTo(TextUtil.estimateTokens(c.text()));
			assertThat(c.section()).isEqualTo("Item 7 MD&A");
			assertThat(c.chunkNo()).isEqualTo(i + 1);
			if (i < chunks.size() - 1) {
				assertThat(c.tokenEstimate()).isGreaterThanOrEqualTo(800);
				// Overlap: the next chunk repeats the tail (last sentence included) of this one, under ~80 tokens.
				String next = chunks.get(i + 1).text();
				String lastSentence = c.text().substring(c.text().lastIndexOf("Sentence "));
				String nextFirstSentence = next.substring(0, next.indexOf(". ") + 1);
				assertThat(next).contains(lastSentence);
				assertThat(c.text()).contains(nextFirstSentence);
				int overlapChars = c.text().length() - c.text().indexOf(nextFirstSentence);
				assertThat(TextUtil.tokensForChars(overlapChars)).isLessThanOrEqualTo(Chunker.OVERLAP_TOKENS);
			}
		}
	}

	@Test
	void veryLongSentenceIsSplitAtWords() {
		String longSentence = "word ".repeat(3000).strip();
		List<Chunker.Chunk> chunks = Chunker.chunk(List.of(new Block.Labeled("S", new Block.Paragraph(longSentence, 1))));
		assertThat(chunks).allSatisfy(c -> assertThat(c.tokenEstimate()).isLessThanOrEqualTo(Chunker.MAX_TOKENS));
		assertThat(chunks).allSatisfy(c -> assertThat(c.page()).isEqualTo(1));
	}

	@Test
	void sectionAndPageChangesStartNewChunks() {
		List<Chunker.Chunk> chunks = Chunker.chunk(List.of(
				new Block.Labeled("A", new Block.Paragraph("First page text.", 1)),
				new Block.Labeled("A", new Block.Paragraph("Second page text.", 2)),
				new Block.Labeled("B", new Block.Paragraph("Other section.", 2))));
		assertThat(chunks).extracting(Chunker.Chunk::text)
			.containsExactly("First page text.", "Second page text.", "Other section.");
		assertThat(chunks).extracting(Chunker.Chunk::page).containsExactly(1, 2, 2);
	}

	@Test
	void tablesAreOwnChunksAndRowsAreNeverSplit() {
		List<String> rows = new ArrayList<>();
		for (int i = 0; i < 120; i++) {
			rows.add("Line item " + i + " | Three Months Ended Oct 31, 2026 | $" + (1000 + i) + "\n"
					+ "Line item " + i + " | Nine Months Ended Oct 31, 2026 | $" + (3000 + i));
		}
		List<Block.Labeled> blocks = List.of(
				new Block.Labeled("Item 8 Financial Statements", new Block.Paragraph("Intro paragraph.", null)),
				new Block.Labeled("Item 8 Financial Statements",
						new Block.Table("CONSOLIDATED STATEMENTS OF INCOME", "(In millions)", rows, null)));
		List<Chunker.Chunk> chunks = Chunker.chunk(blocks);

		assertThat(chunks.get(0).text()).isEqualTo("Intro paragraph.");
		List<Chunker.Chunk> tableChunks = chunks.subList(1, chunks.size());
		assertThat(tableChunks).hasSizeGreaterThan(1);
		assertThat(tableChunks.get(0).text()).startsWith("Table: CONSOLIDATED STATEMENTS OF INCOME\n(In millions)\n");
		assertThat(tableChunks.get(1).text())
			.startsWith("Table: CONSOLIDATED STATEMENTS OF INCOME (continued)\n(In millions)\n");
		for (Chunker.Chunk c : tableChunks) {
			assertThat(c.tokenEstimate()).isLessThanOrEqualTo(Chunker.MAX_TOKENS);
		}
		for (String row : rows) {
			assertThat(tableChunks.stream().filter(c -> c.text().contains(row + "\n") || c.text().endsWith(row)))
				.as("row kept whole in exactly one chunk").hasSize(1);
		}
	}


	@Test
	void noteChangeStartsNewChunkAndNamesUntitledTables() {
		List<Chunker.Chunk> chunks = Chunker.chunk(List.of(
				new Block.Labeled("Item 8", "Note 13 Leases", new Block.Paragraph("Lease text.", null)),
				new Block.Labeled("Item 8", "Note 14 Segment Information", new Block.Paragraph("Segment text.", null)),
				new Block.Labeled("Item 8", "Note 14 Segment Information",
						new Block.Table(null, "(in millions)", List.of("Net sales | 2025 Americas | $178,353"), null))));
		assertThat(chunks).extracting(Chunker.Chunk::subsection)
			.containsExactly("Note 13 Leases", "Note 14 Segment Information", "Note 14 Segment Information");
		assertThat(chunks.get(2).text()).startsWith("Table: Note 14 Segment Information\n(in millions)\n");
	}


	@Test
	void proseChunksCarryNearestHeadingLine() {
		List<Chunker.Chunk> chunks = Chunker.chunk(List.of(
				new Block.Labeled("Item 7 MD&A", new Block.Paragraph("CREDIT RISK MANAGEMENT", null)),
				new Block.Labeled("Item 7 MD&A", new Block.Paragraph(prose(150, "c"), null)),
				new Block.Labeled("Item 7 MD&A", new Block.Paragraph("JPMorgan Chase & Co./2025 Form 10-K 53", null)),
				new Block.Labeled("Item 8", new Block.Paragraph("Text in a new section.", null))));
		assertThat(chunks.get(0).heading()).isEqualTo("CREDIT RISK MANAGEMENT");
		assertThat(chunks.get(1).heading()).isEqualTo("CREDIT RISK MANAGEMENT"); // later chunk, same heading
		assertThat(chunks.get(chunks.size() - 1).heading()).isNull();             // reset on section change
		assertThat(Chunker.isHeadingLike("Net sales increased 5% in the quarter.")).isFalse();
		assertThat(Chunker.isHeadingLike("The Procter & Gamble Company 23")).isFalse();
	}

}
