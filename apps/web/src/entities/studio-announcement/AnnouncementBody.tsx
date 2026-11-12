export function AnnouncementBody({ body }: { body: string }) {
  return <p style={{ whiteSpace: 'pre-line', overflowWrap: 'anywhere', wordBreak: 'keep-all' }}>{body}</p>;
}
