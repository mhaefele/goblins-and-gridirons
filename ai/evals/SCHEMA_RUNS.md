# Schema overnight ledger

Comparison notebook for **catalog-era** overnights. Each schema that we overnight
gets its own section below. The first three subheaders are meant to be enough to know
where we are (what changed → how it compared → what to try next); challenges and
detail come after. Schema **26** is the frozen baseline; **27** is the first full
write-up. See [How to write the next schema section](#how-to-write-the-next-schema-section)
at the end of this file.

When a new overnight finishes, add a **Schema N** section in that shape, park a
baseline JSON if useful, and keep the live tick log next to the run.

- Live tick log: [`schema27_overnight_tracker.md`](schema27_overnight_tracker.md)
- Frozen schema-26 numbers: [`schema26_overnight_baseline.json`](schema26_overnight_baseline.json)
- Pass bar / upgrade design: [`../PPO_STRATEGY.md`](../PPO_STRATEGY.md) (§ Overnight measurement, § Next model upgrades)
- Card text: [`../../reference/cards.md`](../../reference/cards.md)

**Primary metric (`claim_Ep`):** mean soft-mask-**off** `opening_expected_p_best_mean`
on `CLAIM_*` / `DENY_*` / `CHALLENGE_*`. Board guardrails (`board_Ep`, `board_US`)
should stay within about −10% relative of the prior overnight.

### Open follow-ups (from schema 27)

Curriculum / grading / verbose-hygiene work queued after the overnight read — owned
under [`BACKLOG.md`](../BACKLOG.md), not another schema bump.

1. **PASS credit anywhere in the turn** — one-shot claim throws (Connect, …): grade
   PASS when a mid-turn throw is still Connect-eligible / `claimsFocus`, not only the
   frozen opening PASS id.
   → [AI2.17b checkbox](../BACKLOG.md#ai217b--missed-challenge-claims)
2. **Suffix curriculum — last claim step first** — early difficulties for multi-step /
   3-claim drills open with only the final claimable move left; lengthen the prefix
   as difficulty rises.
   → [AI2.17c checkbox](../BACKLOG.md#ai217c--missed-clean-sweep)
3. **Verbose multi-step strip: report the important decision** — Clean Sweep–style
   `s0=…; s1=…; …; s6=…` lines dump every opening-turn step. Pick the decision that
   matters (often not s0 replace / not the first RPA) and print that plus maybe a
   short follow-up, instead of the full chain. Cousin of Suggested improvement #3
   (don’t trust opening Ep on fat-mask / multi-step drills).
   → [Prime checkbox](../BACKLOG.md#prime--do-before-more-curriculum-polish)

## Contents

- [Open follow-ups (from schema 27)](#open-follow-ups-from-schema-27)
- [Schema 27](#schema-27)
  - [What changed](#what-changed)
  - [Comparison to schema 26](#comparison-to-schema-26)
  - [Suggested improvements](#suggested-improvements)
  - [Where challenges are](#where-challenges-are)
  - [Details](#details)
- [Schema 26](#schema-26)
  - [What shipped](#what-shipped)
  - [Where claims were weak at freeze](#where-claims-were-weak-at-freeze)
- [How to write the next schema section](#how-to-write-the-next-schema-section)

---

## Schema 27

Overnight 2026-11-19→20 (stopped mid scenario_b after Spring `:18080` dropped). Pipeline
was dump → pack → clone → scenario_a → scenario_b; last live cycles were ~9–10.

### What changed

Schema 27 kept the schema-26 complete-move gym (`Discrete(1870)`) and grew the packed
obs from **2812 → 2825** (+13). The new facts are an ordered **turn action log** (six
slots of actor + verb) and **`heldBallAtActionWindowOpen`** (us / not-us at
PLAYER_ACTION / SEED). That is Phase 1 of the claim-performance plan in
[`PPO_STRATEGY.md` § D](../PPO_STRATEGY.md#d-challenge-card-performance-whats-missing):
give the feedforward policy Markov history it cannot invent from one board frame.
Card progress / can-solve fields were deliberately deferred until overnight evidence
said the log alone was not enough.

### Comparison to schema 26

**Verdict:** partial improvement — claim quality climbed toward schema 26 late in the
run (~0.86×) and boards recovered near the guardrail, but we never hit the **1.5×**
claim pass bar before the wipe stopped.

Early scenario_b (around cycles 8–9) sat well under the schema-26 claim bar — claim
opening mass roughly half to two-thirds of 26, with soft board numbers. After clone,
the floor also left eight drills cold at d0 (mostly multi-step claims, plus an
almost-pass on loose-ball run). That alone looked grim.

By cycles 9→10 the story improved. Claim_Ep climbed toward the high-0.3s
(~0.83–0.86× of 26), and board_Ep / board_US moved back near the −10% guardrail.
Several floor cold fails (Keep Running, Huddle Up, later Hold the Pit climbing
d1→d2) showed that the turn log plus RL *can* teach some of the multi-step family.
What was still missing: a convincing All Hands / Clean Sweep finish rate, and enough
claim_Ep headroom to clear 1.5×.

Pass bar for this overnight: claim_Ep ≥ **1.5×** schema 26 (→ **≥ 0.692**), and
board_Ep / board_US within −10% of 26 (→ Ep ≥ **0.690**, US ≥ **0.834**).

| Run | Stage at freeze | claim_Ep | vs 26 | board_Ep | board_US | Notes |
|-----|-----------------|---------:|------:|---------:|---------:|-------|
| **26** (baseline) | scenario_b last_eval | **0.461** | — | **0.767** | **0.927** | No turn log. Clone ~1.28 @ ep7 |
| **27** (stopped) | scenario_b ~cycle 10 | ~**0.38–0.40** | ~**0.83–0.86×** | ~**0.70** | ~**0.89** | Early b was ~0.23–0.31. Clone **1.257** @ ep7; floor **20/34** →d5 |

### Suggested improvements

Wait for a settled overnight (or a deliberate resume) before spending another schema
bump. When claim_Ep plateaus with calm KL, prioritize in this order:

1. **Card progress / can-solve fields (Phase 2)** for All Hands, Star Turn, and Clean
   Sweep — remaining players/types, budgeted types on the star, and which trio cards
   are still open. Design lock and shape:
   [`PPO_STRATEGY.md` § D](../PPO_STRATEGY.md#d-challenge-card-performance-whats-missing)
   and the Phase-2 recommendation under
   [Next model upgrades](../PPO_STRATEGY.md#next-model-upgrades). Curriculum cousins:
   [AI2.17b missed challenge claims](../BACKLOG.md#ai217b--missed-challenge-claims),
   [AI2.17c missed Clean Sweep](../BACKLOG.md#ai217c--missed-clean-sweep) (including
   the suffix-curriculum idea).

2. **Do not lengthen the turn log** for Hold the Pit / Connect / Fan Out. If those stay
   blind after Phase 2 (or after a long calm-KL stretch without it), that is dest/target
   binding — thin catalog move sidecar /
   [`PPO_STRATEGY` § B](../PPO_STRATEGY.md#b-fixed-catalog-aligned-sidecar-gym_catalog_n--f)
   or deferred spatial revisit
   [D0b](../action-heads/BACKLOG.md#d0b-spatial-gather-interim), not more history.
   Related ownership: [AI2.10](../BACKLOG.md#ai210--legal-move-inputs--obs-dict-shape),
   [AI2.8](../BACKLOG.md#ai28--evaluate-obs-enrichment-vs-truncated-legals) (only if
   rules-learning itself is the bottleneck).

3. **Training / eval hygiene, not obs:** stop trusting opening Ep on fat-mask drills
   like All Hands (`n_pref ≈ legal`) — soft-mask is exposure, not a grade, and a wide
   accurate set (PASS lines and/or fail distractors) makes Ep/rank easy to misread.
   Track claim rate and joint player×type success. Optional curriculum slap for free
   Reserves on Star Turn boards. Leave Loose Ball Run obs alone. Same hygiene problem
   shows up in multi-step verbose strips (`s0…s6` on Clean Sweep) — see
   [Open follow-ups #3](#open-follow-ups-from-schema-27).

### Where challenges are

The interesting failures are **not** one bucket. Soft-mask-off evals from the morning
of 2026-11-20 (plus the post-clone floor) split into a few distinct misses. (Episode
counts and examples live under [Details](#details).)

**All Hands!** (*Claim if, this turn, your team has made at least three different kinds
of Action using at least three different players.*) is a joint player×type problem.
Opening soft-mask paints almost every legal, so Ep/rank look fine while the model
still same-body chains (block then run with the same player, then a Reserve). Wins
hit both constraints; losses often get three types *or* three players, not both.

**Star Turn!** (*Claim if one of your players made an Action and has now made at least
three different Player Actions this turn — free Actions don't count.*) keeps leaving
the tagged star for dugout Reserves. Expected (`*`) star lines are often touched once,
then abandoned; free Reserves never advance the card.

**Hold the Pit!**, **Fan Out!**, and **Connect!** are dest/target problems, not history
problems. Hold the Pit (*finish an Action on a Trapdoor while an opponent holds a
ball*) almost never visits the trapdoor square. Fan Out (*after Run/Sidestep, nobody
is next to a teammate*) dilutes into a huge preferred soup and still misses. Connect
(*complete a Throw — hand-offs don't count*) throws often enough but almost never at
the annotated receiver.

**Clean Sweep** (*claim all three active challenges in one turn for +2*) routinely
banks one or two of Grab It! / Drop Them! / Huddle Up! and dies before the third. That
is a remaining-card checklist miss mid-turn.

Less scary than the floor: **Keep Running!** and **Huddle Up!** recovered hard under
RL after cold BC floors; **Loose Ball Run** is sparse credit (schema 26 already solved
it overnight); **Lock Them Down!** climbed after an early floor fail.

### Details

Supporting numbers and episode-level reads. In logged `first_turn_actions`, `*` means
the chosen legal was an **expected / passing** drill move (`expectedScenarioMove` /
PASS path) — not soft-mask. Soft-mask is a separate train exposure channel (often the
PASS set, sometimes intentional fail distractors); it is **off** at these evals and is
not what `*` marks. `+` means a claim was satisfied on that action; `!` is a touchdown.
(Policy-menu dumps use `*` for passing and `sm` for soft-mask when both are shown.)
Eval JSONs live under `ai/output/evals/baseline/`.

#### What the evals say the model is missing

**All Hands!** — On a 100-episode d0 eval, the 17 US wins almost always hit both
constraints. The 82 THEM losses: 31 had three types, 52 had three players, only 16 had
both, and 30 reused the same player on the first two actions. Example miss:
`block(4,13→5,13)* → run(4,13→3,13) → reserves(p1)*`. Two actions were on the PASS /
expected set; still only two pitch actors. Opening Ep ≈ 0.38 at rank 1 with
`n_pref ≈ legal ≈ 167` — the soft-mask-width metric is misleading here.

**Star Turn!** — About 1/20 US at d0. THEM sequences are almost all `reserves ↔ run`
(kind totals in one eval: 34 reserves, 20 runs, 4 marks, 3 blocks). About half of THEM
episodes still touched at least one expected (`*`) star line, then abandoned it for
Reserves. The lone US success was `mark → block → skip → run` on the same player.

**Hold the Pit!** — Ep ≈ 0.036, rank ≈ 9, `n_pref ≈ 1.6`. Every PASS ended a Run on
trapdoor **(6,8)**; THEM had **0/16** expected (`*`) hits and almost never visited that
square.

**Fan Out!** — Ep ≈ 0.066, rank ≈ 11, `n_pref ≈ 137`. THEM **0/17** expected (`*`) hits
despite a wide advancing soft-mask set.

**Connect!** — Ep ≈ 0.031, rank ≈ 43, `n_pref = 1`. Throws in ~10/20 episodes, almost
never the expected (`*`) / claiming receiver; only one clear Connect claim in the sample.

**Clean Sweep** — Claims-per-episode at d0 ≈ `{0:1, 1:10, 2:8, 3:1}`. Typical stop after
two: `block*+ (Drop Them!) → foul → run*+ (Grab It!)` with no Huddle Up!.

**Recoveries:** Keep Running! went from floor 10/20 @ d0 to 18/20 @ d1 (mostly
`run→run→run`; low Ep is fat Run soup with rank ≈ 1). Huddle Up! went from floor 4/20
to 98/100 @ d0. Lock Them Down! failed the floor at d1 and later hit 18/20 @ d2. Loose
Ball Run remains a credit drill (schema 26 overnight already had it at d5 / Ep ≈ 0.83).

#### Clone floor and mid-ladder

Post-clone floor probe: 20 games/level, climb until fail. **20 / 34** drills reached d5.

Cold at d0:

| Drill | Floor | Read |
|-------|------:|------|
| Hold the Pit! | **0/20** | Needle dest |
| Clean Sweep | **1/20** | Partial 1–2/3 claims |
| Huddle Up! | **4/20** | Later recovered under RL |
| All Hands! | **5/20** | Joint player×type |
| Star Turn! | **5/20** | Leaves star for free Reserves |
| Deny Lock Them Down | **6/20** | Single correct Block; exposure-only |
| Keep Running! | **10/20** | Later recovered under RL |
| Loose Ball Run | **16/20** | Sparse credit — not obs |

Climbed then failed mid-ladder on the floor: Lock Them Down! @ d1 (later climbs),
Connect! @ d2, Send Them Off! via Foul @ d2, Fan Out! @ d3, Send Them Off! via Block
@ d4, Drop Them! @ d5 (near-ceiling noise).

For “were these already weak before the turn log?” see
[Schema 26 — Where claims were weak at freeze](#where-claims-were-weak-at-freeze).

---

## Schema 26

Frozen baseline parked before the schema-27 wipe
([`schema26_overnight_baseline.json`](schema26_overnight_baseline.json)). This ledger
did not exist yet when 26 ran, so the section is lean: what that overnight was, and
where claims still hurt at freeze. Schema 27’s comparison points here.

### What shipped

Complete-move catalog gym `Discrete(1870)`, packed obs **2812**, no turn log and no
`heldBallAtActionWindowOpen`. Scenario_b last_eval after the catalog-26 overnight:
claim_Ep **0.461**, board_Ep **0.767**, board_US **0.927**, clone early-stop ~epoch 7
at loss ~1.28.

### Where claims were weak at freeze

Soft-mask-off last_eval — claim drills that still looked weak after the schema-26
overnight (low Ep, high rank, and/or poor finish rate):

| Drill | d | Ep | rank | WR | Note |
|-------|--:|---:|-----:|---:|------|
| Connect! | 4 | 0.008 | 84 | 0.05 | Opening mass almost gone |
| Star Turn! | 0 | 0.041 | 10 | 0.10 | Rarely finishes three budgeted types |
| Thread the Needle! | 4 | 0.063 | 38 | 0.35 | Hard throw line |
| Send Them Off! via Foul | 4 | 0.094 | 32 | 0.45 | Foul path |
| Hold the Pit! | 1 | 0.122 | 18 | 0.35 | Trapdoor dest already thin |
| Huddle Up! | 1 | 0.124 | 3.8 | 0.80 | WR ok; opening mass thin |
| Fan Out! | 3 | 0.283 | 4.6 | 0.65 | Mid-ladder |
| Keep Running! | 1 | 0.326 | 1.0 | 0.60 | Rank ok; not ceiling |
| All Hands! | 0 | 0.457 | 1.0 | 0.25 | Ep middling; finish rate poor |
| Clean Sweep | 0 | 0.803 | 1.0 | **0.00** | Opening looks sharp; never finishes the trio |

Boards were in better shape at this freeze (e.g. Loose Ball Run at d5 / Ep ≈ 0.83 /
WR 1.0) — the overnight pain was concentrated on claims.

---

## How to write the next schema section

When schema **N** gets an overnight, append a new `## Schema N` block **above** this
howto (so newest schema stays near the top of the Contents, or add it in order — either
is fine as long as the TOC is updated). Use this shape every time:

1. **What changed** — pack / gym / obs delta vs the previous schema; one short paragraph
   on intent (what bet this bump was making).
2. **Comparison to schema N−1** — open with a one-sentence **Verdict** (improved / not /
   partial, and why). Then prose (what moved?), then a small numbers table. State the
   pass bar explicitly.
3. **Suggested improvements** — short, ordered, with links into
   [`PPO_STRATEGY.md`](../PPO_STRATEGY.md), [`BACKLOG.md`](../BACKLOG.md), and
   [`action-heads/BACKLOG.md`](../action-heads/BACKLOG.md) as relevant. This is the
   “what should we do next?” skim; keep it readable without the drill deep-dive.
4. **Where challenges are** — narrative of the failure *mechanisms*, with card wording
   quoted inline from [`reference/cards.md`](../../reference/cards.md). No separate
   drill cheat sheet. Point at Details for episode counts.
5. **Details** — eval episode reads, floor / mid-ladder tables, anything that backs
   the story for *this* schema. Soft-mask-off only for claim_Ep judgments. Point at
   the prior schema’s section for “already weak before?” — do not nest the prior
   schema’s freeze table under the new schema’s Details.

Also: update the top **Contents**, park a `schemaN_overnight_baseline.json` when the
run is frozen, and keep a `schemaN_overnight_tracker.md` (or equivalent) for the live
tick log. Same-schema re-wipes that are not a wire bump can still get a subsection or
a new run row under the current schema — say so in the comparison notes rather than
inventing a schema number.

A parked baseline that never got a full write-up in this ledger (like schema **26**)
can stay lean: what shipped + where challenges were at freeze. Full template starts
with the first overnight we document end-to-end (**27** onward).
