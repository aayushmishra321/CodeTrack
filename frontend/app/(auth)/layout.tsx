import { BrandPanel, MobileBrand } from "@/components/app/auth-brand";
import { ThemeToggle } from "@/components/app/topbar";

export default function AuthLayout({ children }: { children: React.ReactNode }) {
  return (
    <div className="grid min-h-screen overflow-x-clip lg:grid-cols-2">
      <BrandPanel />
      <div className="relative flex flex-col overflow-hidden bg-gradient-to-br from-sky-100 via-white to-teal-100 dark:from-[#0b1230] dark:via-[#070d27] dark:to-[#0a1f26]">
        {/* soft colour blobs behind the glass card */}
        <div aria-hidden className="pointer-events-none absolute -right-24 -top-24 size-96 rounded-full bg-blue-500/30 blur-3xl" />
        <div aria-hidden className="pointer-events-none absolute -bottom-24 -left-16 size-96 rounded-full bg-teal-400/30 blur-3xl" />
        <div className="relative flex justify-end p-4"><ThemeToggle /></div>
        <main id="main" className="mx-auto flex w-full max-w-md flex-1 flex-col justify-center px-4 pb-12 sm:px-6">
          <MobileBrand />
          <div className="relative">
            {/* stacked glass layers behind the card give it depth */}
            <div aria-hidden className="absolute inset-x-6 -bottom-3 top-6 rounded-3xl border border-white/60 bg-white/40 shadow-lg dark:border-white/10 dark:bg-white/5" />
            <div aria-hidden className="absolute inset-x-3 -bottom-1.5 top-3 rounded-3xl border border-white/60 bg-white/50 shadow-lg dark:border-white/10 dark:bg-white/5" />
            <div className="relative rounded-3xl border border-white/70 bg-white/70 p-6 shadow-[0_1px_0_rgba(255,255,255,0.9)_inset,0_30px_70px_-20px_rgba(10,60,160,0.45)] backdrop-blur-2xl dark:border-white/15 dark:bg-[#10183a]/70 sm:p-8">{children}</div>
          </div>
        </main>
      </div>
    </div>
  );
}
