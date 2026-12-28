export const BANNER_TEXT =
  'Demo data (seeded). Sources curated by the builder, not expert approved. Not investment advice.'

export function Banner() {
  return (
    <div className="banner" role="note">
      {BANNER_TEXT}
    </div>
  )
}
