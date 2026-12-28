/** The top notice on pages that are not built yet. */
export function PreviewNotice() {
  return (
    <p className="notice" role="note">
      <span className="tag tag-accent">Preview</span>
      <span>Preview. This screen is not built yet. The data below is sample data.</span>
    </p>
  )
}
