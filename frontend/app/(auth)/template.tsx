/** A template (unlike a layout) remounts on every navigation, so each auth page fades in. */
export default function AuthTemplate({ children }: { children: React.ReactNode }) {
  return <div className="auth-in">{children}</div>;
}
