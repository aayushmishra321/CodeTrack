export type Difficulty = "EASY" | "MEDIUM" | "HARD";
export type Status = "NOT_STARTED" | "ATTEMPTED" | "SOLVED" | "NEEDS_REVISION" | "MASTERED";
export type Period = "THIRTY_DAYS" | "THREE_MONTHS" | "SIX_MONTHS" | "MORE_THAN_SIX_MONTHS" | "ALL";

export const PERIODS: { id: Period; label: string }[] = [
  { id: "THIRTY_DAYS", label: "Last 30 days" },
  { id: "THREE_MONTHS", label: "Last 3 months" },
  { id: "SIX_MONTHS", label: "Last 6 months" },
  { id: "MORE_THAN_SIX_MONTHS", label: "More than 6 months" },
  { id: "ALL", label: "All time" },
];

export const STATUSES: { id: Status; label: string }[] = [
  { id: "NOT_STARTED", label: "Not started" },
  { id: "ATTEMPTED", label: "Attempted" },
  { id: "SOLVED", label: "Solved" },
  { id: "NEEDS_REVISION", label: "Needs revision" },
  { id: "MASTERED", label: "Mastered" },
];

export type Page<T> = { items: T[]; total: number; page: number; size: number };
export type DifficultyCounts = { easy: number; medium: number; hard: number };
export type TopicRef = { name: string; slug: string };

export type CompanyCard = {
  id: number; name: string; slug: string; initials: string; totalProblems: number;
  difficulty: DifficultyCounts; avgFrequencyScore: number | null; solvedCount?: number | null;
};
export type CompanyDetail = {
  company: CompanyCard; problemsByPeriod: Record<Period, number>; topics: { name: string; slug: string; count: number }[];
};
export type ProblemRow = {
  id: number; slug: string; title: string; difficulty: Difficulty; url: string; frequencyScore: number | null; period: Period | null;
  topics: TopicRef[]; companyCount: number; userStatus?: Status | null; bookmarked?: boolean | null; solved?: boolean | null;
};
export type ProblemDetail = {
  id: number; slug: string; title: string; difficulty: Difficulty; url: string; topics: TopicRef[];
  companies: { company: string; companySlug: string; frequencyByPeriod: Partial<Record<Period, number>> }[]; note: string;
};
export type TopicCard = { id: number; name: string; slug: string; totalProblems: number; difficulty: DifficultyCounts; solvedCount?: number | null };

export type Progress = {
  problemSlug: string; title: string; status: Status; attemptCount: number; firstAttemptedAt?: string; lastAttemptedAt?: string; solvedAt?: string;
  timeSpentSeconds: number; language?: string; confidence?: number; revisionDueAt?: string; timeComplexity?: string; spaceComplexity?: string;
  usedHints: boolean; solvedExternally: boolean;
};

export type Preferences = {
  preferredLanguage: string; dailyGoal: number; timeZone: string; interviewDate?: string; profilePublic: boolean; leaderboardOptIn: boolean;
  theme: string; notifyEmail: boolean; notifyDailyChallenge: boolean; skillLevel: string;
};
export type Profile = {
  id: number; email: string; displayName: string; avatarUrl?: string; emailVerified: boolean; provider?: "LOCAL" | "AUTH0"; roles: string[]; preferences: Preferences; targetCompanies: string[];
};

export type ProblemRef = { slug: string; title: string; difficulty: Difficulty; status: Status; reason?: string };
export type Dashboard = {
  totalProblems: number; totalCompanies: number; solved: { easy: number; medium: number; hard: number; total: number }; byStatus: Record<string, number>;
  currentStreak: number; longestStreak: number; dailyGoal: number; solvedToday: number; solvedLast7Days: number; interviewDate?: string; daysToInterview?: number;
  avgSolveMinutes?: number; avgSolveSamples: number; accuracy: { percent?: number; accepted: number; total: number; reason: string }; revisionDue: number; timeZone: string;
  heatmap: { date: string; active: number; solved: number }[]; week: { date: string; active: number; solved: number }[];
  recent: ProblemRef[]; continuePracticing: ProblemRef[]; recommended: ProblemRef[];
  topicMastery: { name: string; slug: string; solved: number; total: number }[];
  companyProgress: { name: string; slug: string; solved: number; total: number; target: boolean }[];
};

export type DatasetInfo = {
  companies: number; uniqueProblems: number; topics: number; notes: string[];
  lastImport?: { sourceCommit?: string; sourceCommitDate?: string; sourceStatedAsOf?: string; sourceLicense?: string; finishedAt?: string };
};

// ---- Phase 4
export type Outcome = "AGAIN" | "HARD" | "GOOD" | "EASY";
export type RevisionItem = { slug: string; title: string; difficulty: Difficulty; status: Status; dueAt: string; intervalDays: number; reviewCount: number; lastReviewedAt?: string; reason: string; overdue: boolean };
export type RevisionSummary = { dueNow: number; dueNext7Days: number; total: number; reviewedLast7Days: number };
export type Daily = { date: string; problem?: { slug: string; title: string; difficulty: Difficulty; status: Status }; reason?: string; completed: boolean; completedAt?: string; completedDays: number; recent: { date: string; completed: boolean }[]; note?: string };
export type PlanStats = { total: number; done: number; missed: number; dueToday: number };
export type Plan = { id: number; name: string; companyName?: string; companySlug?: string; startDate: string; interviewDate?: string; skillLevel: string; dailyQuestions?: number; minutesPerDay?: number; createdAt: string; stats: PlanStats };
export type PlanTask = { id: number; slug: string; title: string; difficulty: Difficulty; scheduledDate: string; status: "PENDING" | "DONE" | "MISSED" | "RESCHEDULED"; progress: Status };
export type PlanDetail = { plan: Plan; tasks: PlanTask[]; basis: string };
export type PlanToday = { planId: number; planName: string; slug: string; title: string; difficulty: Difficulty; scheduledDate: string; overdue: boolean };
export type MockItem = { slug: string; title: string; difficulty: Difficulty; status: Status };
export type MockAssessment = { id: number; title: string; companyName?: string; durationMinutes: number; createdAt: string; problems: MockItem[]; attempts: number };
export type MockResult = { slug: string; outcome: "SOLVED" | "PARTIAL" | "UNSOLVED"; minutes?: number | null };
export type MockAttempt = { id: number; assessmentId: number; title: string; status: "IN_PROGRESS" | "SUBMITTED" | "EXPIRED"; startedAt: string; endsAt: string; submittedAt?: string; secondsLeft: number; late: boolean;
  solved?: number; total?: number; scorePercent?: number; problems: MockItem[]; results: MockResult[]; note?: string };
export type NoteKind = "NOTE" | "SNIPPET" | "PATTERN" | "MISTAKE";
export type Note = { id: number; kind: NoteKind; title: string; bodyMd: string; problemSlug?: string; problemTitle?: string; companySlug?: string; topicSlug?: string; createdAt: string; updatedAt: string };
export type Collection = { id: number; name: string; description?: string; problemCount: number; createdAt: string };
export type CollectionDetail = { collection: Collection; problems: MockItem[] };
export type TopicStat = { name: string; slug: string; total: number; solved: number; started: number; needsRevision: number };
export type Analytics = {
  totals: { solved: number; attempted: number; needsRevision: number; mastered: number; timeSpentSeconds: number; avgSolveMinutes?: number; avgSolveSamples: number };
  byDifficulty: { difficulty: Difficulty; solved: number; total: number }[]; topics: TopicStat[]; weakTopics: TopicStat[]; weakTopicDefinition: string;
  weekly: { weekStart: string; solved: number }[]; activity: { date: string; actions: number }[]; companies: { name: string; slug: string; solved: number; total: number }[];
  confidence: { label: string; count: number }[]; languages: { label: string; count: number }[];
  revision: { dueNow: number; scheduled: number; reviewsLast30Days: number }; mocks: { submitted: number; avgSelfReportedScorePercent?: number }; timeZone: string;
};
export type ActivityItem = { occurredAt: string; type: string; label: string; slug?: string; title?: string; verified: boolean };
