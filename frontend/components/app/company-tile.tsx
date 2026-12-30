import { hueOf } from "@/lib/utils";

/** No logo assets are licensed, so companies get a deterministic initials tile. */
export function CompanyTile({ name, initials, size = 40 }: { name: string; initials: string; size?: number }) {
  const h = hueOf(name);
  return (
    <span aria-hidden className="grid shrink-0 place-items-center rounded-lg font-semibold" style={{ width: size, height: size, fontSize: size * 0.36, background: `hsl(${h} 45% 45% / 0.16)`, color: `hsl(${h} 60% 24%)` }}>
      <span className="dark:hidden">{initials}</span><span className="hidden dark:inline" style={{ color: `hsl(${h} 70% 72%)` }}>{initials}</span>
    </span>
  );
}
