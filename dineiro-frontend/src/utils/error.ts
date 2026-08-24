// Extract the §6 error-envelope message from an Axios error (S8).
export function errMsg(e: unknown): string {
  if (typeof e === 'object' && e !== null && 'response' in e) {
    const res = (e as { response?: { data?: { error?: string } } }).response;
    if (res?.data?.error) return res.data.error;
  }
  return e instanceof Error ? e.message : String(e);
}
