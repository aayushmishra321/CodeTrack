"use client";
import { useMutation } from "@tanstack/react-query";
import { useTheme } from "next-themes";
import { useRouter } from "next/navigation";
import { useState } from "react";
import { toast } from "sonner";
import { Button } from "@/components/ui/button";
import { Card, CardBody, CardHeader } from "@/components/ui/card";
import { Checkbox, PageHeader } from "@/components/ui/misc";
import { Field, Input, Select } from "@/components/ui/input";
import { api } from "@/lib/api";
import { RequireAuth, useAuth } from "@/lib/auth";
import type { Profile } from "@/lib/types";
import { usePageTitle } from "@/lib/use-title";

const zones = typeof Intl !== "undefined" && "supportedValuesOf" in Intl ? (Intl as unknown as { supportedValuesOf(k: string): string[] }).supportedValuesOf("timeZone") : ["UTC"];

function Check({ id, label, checked, onChange, hint }: { id: string; label: string; checked: boolean; onChange: (v: boolean) => void; hint?: string }) {
  return <label htmlFor={id} className="flex items-start gap-2 text-sm"><Checkbox id={id} checked={checked} onCheckedChange={(v) => onChange(v === true)} className="mt-0.5" /><span>{label}{hint && <span className="block text-xs text-muted-foreground">{hint}</span>}</span></label>;
}

function Preferences({ user }: { user: Profile }) {
  const { reload } = useAuth();
  const { theme, setTheme } = useTheme();
  const p = user.preferences;
  const [s, setS] = useState({ ...p, interviewDate: p.interviewDate ?? "" });
  const save = useMutation({
    mutationFn: () => api("/users/me", { method: "PATCH", body: {
      preferredLanguage: s.preferredLanguage, dailyGoal: Number(s.dailyGoal), timeZone: s.timeZone, skillLevel: s.skillLevel, theme: s.theme,
      profilePublic: s.profilePublic, leaderboardOptIn: s.leaderboardOptIn, notifyEmail: s.notifyEmail, notifyDailyChallenge: s.notifyDailyChallenge,
      ...(s.interviewDate ? { interviewDate: s.interviewDate } : { clearInterviewDate: true }) } }),
    onSuccess: async () => { await reload(); toast.success("Settings saved"); }, onError: (e) => toast.error(e.message),
  });
  return (
    <Card>
      <CardHeader title="Preferences" />
      <CardBody>
        <form className="space-y-4" onSubmit={(e) => { e.preventDefault(); save.mutate(); }}>
          <div className="grid gap-4 sm:grid-cols-2">
            <Field label="Theme" htmlFor="theme"><Select id="theme" className="w-full" value={theme ?? "system"} onChange={(e) => { setTheme(e.target.value); setS({ ...s, theme: e.target.value }); }}><option value="system">System</option><option value="light">Light</option><option value="dark">Dark</option></Select></Field>
            <Field label="Preferred language" htmlFor="lang"><Select id="lang" className="w-full" value={s.preferredLanguage} onChange={(e) => setS({ ...s, preferredLanguage: e.target.value })}><option value="java">Java</option><option value="python">Python</option><option value="cpp">C++</option><option value="javascript">JavaScript</option></Select></Field>
            <Field label="Daily goal (problems)" htmlFor="goal" hint="Weekly target is seven times this."><Input id="goal" type="number" min={1} max={50} value={s.dailyGoal} onChange={(e) => setS({ ...s, dailyGoal: Number(e.target.value) })} /></Field>
            <Field label="Skill level" htmlFor="skill"><Select id="skill" className="w-full" value={s.skillLevel} onChange={(e) => setS({ ...s, skillLevel: e.target.value })}><option value="BEGINNER">Beginner</option><option value="INTERMEDIATE">Intermediate</option><option value="ADVANCED">Advanced</option></Select></Field>
            <Field label="Time zone" htmlFor="tz" hint="Streaks and daily goals follow your calendar day."><Select id="tz" className="w-full" value={s.timeZone} onChange={(e) => setS({ ...s, timeZone: e.target.value })}>{(zones.includes(s.timeZone) ? zones : [s.timeZone, ...zones]).map((z) => <option key={z}>{z}</option>)}</Select></Field>
            <Field label="Interview date" htmlFor="idate" hint="Optional. Shows a countdown on your overview."><Input id="idate" type="date" value={s.interviewDate} onChange={(e) => setS({ ...s, interviewDate: e.target.value })} /></Field>
          </div>
          <fieldset className="space-y-3"><legend className="mb-1 text-sm font-medium">Privacy and notifications</legend>
            <Check id="pub" label="Public profile" checked={s.profilePublic} onChange={(v) => setS({ ...s, profilePublic: v })} hint="Stored now. Public profile pages are not built yet." />
            <Check id="lb" label="Appear on the leaderboard" checked={s.leaderboardOptIn} onChange={(v) => setS({ ...s, leaderboardOptIn: v })} hint="Optional. Others will see your display name, level and XP, never your email." />
            <Check id="ne" label="Email notifications" checked={s.notifyEmail} onChange={(v) => setS({ ...s, notifyEmail: v })} hint="Stored now. No email is sent until SMTP is configured." />
            <Check id="nd" label="Daily challenge reminder" checked={s.notifyDailyChallenge} onChange={(v) => setS({ ...s, notifyDailyChallenge: v })} hint="Daily challenges arrive in Phase 4." />
          </fieldset>
          <Button type="submit" variant="primary" disabled={save.isPending}>Save preferences</Button>
        </form>
      </CardBody>
    </Card>
  );
}

function Security() {
  const { logout, user } = useAuth();
  const social = user?.provider === "AUTH0";
  const router = useRouter();
  const [cur, setCur] = useState(""), [next, setNext] = useState(""), [del, setDel] = useState(""), [confirmDel, setConfirmDel] = useState(false);
  const change = useMutation({ mutationFn: () => api("/users/me/change-password", { method: "POST", body: { currentPassword: cur, newPassword: next } }),
    onSuccess: () => { toast.success("Password changed. Other sessions were signed out."); setCur(""); setNext(""); }, onError: (e) => toast.error(e.message) });
  const remove = useMutation({ mutationFn: () => api("/users/me", { method: "DELETE", body: { password: del } }),
    onSuccess: async () => { await logout(); toast.success("Your account was deleted"); router.replace("/login"); }, onError: (e) => toast.error(e.message) });
  return (
    <>
      {social ? (
        <Card><CardHeader title="Password" /><CardBody><p className="text-sm text-muted-foreground">You sign in with Google, so there is no CodeTrack password to change. Manage your password and security in your Google account.</p></CardBody></Card>
      ) : <Card><CardHeader title="Change password" /><CardBody>
        <form className="max-w-sm space-y-3" onSubmit={(e) => { e.preventDefault(); change.mutate(); }}>
          <Field label="Current password" htmlFor="cur"><Input id="cur" type="password" autoComplete="current-password" value={cur} onChange={(e) => setCur(e.target.value)} required /></Field>
          <Field label="New password" htmlFor="new" hint="At least 10 characters."><Input id="new" type="password" autoComplete="new-password" value={next} onChange={(e) => setNext(e.target.value)} required minLength={10} /></Field>
          <Button type="submit" variant="primary" disabled={change.isPending}>Change password</Button>
        </form></CardBody></Card>}
      <Card className="border-danger/40"><CardHeader title="Delete account" description="Permanently removes your account, progress, bookmarks and settings. This cannot be undone." /><CardBody>
        {!confirmDel ? <Button variant="danger" onClick={() => setConfirmDel(true)}>Delete my account…</Button> : (
          <form className="max-w-sm space-y-3" onSubmit={(e) => { e.preventDefault(); remove.mutate(); }}>
            <Field label={social ? "Type your email address to confirm" : "Enter your password to confirm"} htmlFor="delpw"><Input id="delpw" type={social ? "email" : "password"} autoComplete={social ? "off" : "current-password"} value={del} onChange={(e) => setDel(e.target.value)} required /></Field>
            <div className="flex gap-2"><Button type="submit" variant="danger" disabled={remove.isPending}>Permanently delete</Button><Button type="button" onClick={() => { setConfirmDel(false); setDel(""); }}>Cancel</Button></div>
          </form>)}
      </CardBody></Card>
    </>
  );
}

export default function SettingsPage() {
  usePageTitle("Settings");
  const { user } = useAuth();
  return (
    <RequireAuth>
      <PageHeader title="Settings" />
      <div className="max-w-3xl space-y-4">{user && <Preferences key={user.id} user={user} />}<Security /></div>
    </RequireAuth>
  );
}
