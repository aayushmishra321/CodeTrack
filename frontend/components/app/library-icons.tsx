import { Binary, Blocks, Boxes, Cpu, Database, FileCode, Infinity as InfinityIcon, Microchip, Network, Plug, Wifi, BookOpen, type LucideIcon } from "lucide-react";

const ICONS: Record<string, LucideIcon> = { network: Network, cpu: Cpu, wifi: Wifi, database: Database, boxes: Boxes, blocks: Blocks, binary: Binary, microchip: Microchip, "file-code": FileCode, infinity: InfinityIcon, plug: Plug };

/** Subject icons are named in the generated manifest; unknown names fall back to a book. */
export function SubjectIcon({ name, className }: { name: string; className?: string }) {
  const Icon = ICONS[name] ?? BookOpen;
  return <Icon className={className} aria-hidden />;
}
