package com.praxis.lab.ingest;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;

/** One paragraph block per PDF page, keeping the page number. */
public final class PdfExtractor {

	private PdfExtractor() {
	}

	public static List<Block> extract(byte[] pdf) {
		try (PDDocument doc = Loader.loadPDF(pdf)) {
			PDFTextStripper stripper = new PDFTextStripper();
			List<Block> out = new ArrayList<>();
			for (int p = 1; p <= doc.getNumberOfPages(); p++) {
				stripper.setStartPage(p);
				stripper.setEndPage(p);
				String raw = stripper.getText(doc).replaceAll("(\\p{L})-\\r?\\n(\\p{Ll})", "$1$2");
				String text = TextUtil.normalize(raw);
				if (!text.isEmpty()) {
					out.add(new Block.Paragraph(text, p));
				}
			}
			return out;
		}
		catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

}
