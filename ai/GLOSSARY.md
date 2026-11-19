# AI glossary (this project)

Terms as we use them in train/docs. Policy detail: [`PPO_STRATEGY.md`](PPO_STRATEGY.md).
Soft-mask: [`ACTION_SAMPLING.md`](ACTION_SAMPLING.md).

**Rule for this file:** expand an acronym the first time it appears
(**words (ACRONYM)**). Do not use an acronym before its definition.

Two sections:

1. **Broad tech** — stock machine-learning / reinforcement-learning / library vocabulary  
2. **This project** — Goblins & Gridirons harness, catalogs, curriculum

---

## Broad tech

### Machine learning (ML)

Algorithms that fit parameters from data rather than hard-coded rules. Our neural nets
are an ML model.

### Reinforcement learning (RL)

Learning by trial and error: an **agent** takes actions in an **environment**, gets
**rewards**, and updates a **policy** to earn more return over time. Distinct from pure
supervised learning (labels) and unsupervised learning (structure only).

### PyTorch

Open-source tensor / deep-learning library (Python). Our feature extractor and policy
networks are PyTorch modules. The RL library we use (**Stable-Baselines3**, defined
below) is built on PyTorch.

### Neural network

Composable math layers (linear, convolution, …) with learnable weights. A **forward
pass** maps inputs → outputs; training adjusts weights.

### Embedding

A learned lookup table: a small integer id (e.g. terrain enum, player index) → a short
float vector the rest of the net can use. Not an acronym — we write **embedding**, not
“emb.”

### Convolutional neural network (CNN)

A neural net that uses **convolution** layers: small filters slide over a spatial grid
and detect local patterns. Good for images and board grids.

**Here:** the pitch is a small grid of per-square embeddings. Stacked convolutions build
a spatial **feature map** `(channels, height, width)` so nearby squares interact. That
map feeds **global average pooling** (value) and **gather** (geometry policy).

### Global average pooling (GAP)

Collapse a spatial feature map `(C, H, W)` to one length-`C` vector by averaging over
all `H×W` locations. One summary of the whole pitch — fine for the **value** head; not
a substitute for knowing *which square* a move names (that’s **gather** / dest).

### Feedforward network

No memory across timesteps: each forward pass uses only the current input. Opposite of
a recurrent net.

### Recurrent neural network (RNN)

A net that carries a **hidden state** from step to step so it can remember earlier
inputs. **Long short-term memory (LSTM)** is a common RNN variant. We do **not** use
RNNs for the live policy — so the observation must carry any history that matters
(**Markov** obs).

### Markov / Markov property

Named after mathematician **Andrey Markov**. A **Markov chain** is memoryless: the next
state depends only on the **current** state, not the full past.

In **reinforcement learning (RL)** this is the **Markov decision process (MDP)** idea:
the current **observation** (or true state) should be enough to choose well. If the
real game still depends on hidden history, the observation is incomplete until you
pack that history in (or use an **RNN**).

### Observation

What the agent sees this step (in Gym: usually a tensor or Dict of tensors). In RL
theory, a fully Markov observation is often called the state; in practice we pack a
partial view and call it the observation.

### Action space

The set of actions the environment accepts. Gym names common shapes:

| Name | Meaning |
|------|---------|
| **Discrete(N)** | One integer `0 .. N-1` (pick one of N labeled choices). |
| **MultiDiscrete** | Several Discrete axes sampled together (e.g. actor and dest separately). |

A **large Discrete** means *N* is big (ours is **1870** complete-move slots). Softmax
over thousands of logits collapses easily; that is why we keep a little **entropy**
pressure.

### Policy

The mapping observation → distribution over actions (what the agent does).

### Value function

A prediction of expected future return from an observation (“how good is this
situation?”). Often called the **critic** when paired with a policy.

### Actor–critic

Training pattern with two roles:

| Role | Job |
|------|-----|
| **Actor** | The **policy** — picks actions. |
| **Critic** | The **value function** — scores states so the actor knows if an outcome was better/worse than expected. |

**Proximal Policy Optimization (PPO)** is an actor–critic method: one update improves
both.

### Advantage

Roughly: “how much better was this action than what the critic expected?” Positive
advantage → increase probability of that action; negative → decrease.

### Generalized Advantage Estimation (GAE)

Standard estimator for advantages from a trajectory of rewards and critic values.
Controlled by `gamma` (discount) and `gae_lambda` (bias/variance tradeoff).

### Proximal Policy Optimization (PPO)

On-policy RL algorithm: collect rollouts with the current policy, estimate advantages
(**GAE**), then update with a **clipped** objective so the new policy cannot move too
far from the old one in one step.

### Clip (PPO)

PPO compares `new_prob / old_prob` for the action that was taken (the **policy ratio**).
**Clipping** caps how much that ratio may help the loss — updates outside
`[1-ε, 1+ε]` (stock `ε=0.2`) don’t get extra credit. Stops one batch from wrecking the
policy.

**Clip fraction** = share of samples in the batch whose ratio hit that ceiling/floor.
High clip fraction ≈ the update is straining against the clip (often unstable).

### Approximate Kullback–Leibler divergence (approx_kl)

How far the new policy’s action distribution moved from the old one (in nats). Large
`approx_kl` ≈ an aggressive update. Our stability tooling watches this.

### Entropy (policy)

Uncertainty of the action distribution. High entropy ≈ exploring many actions; low ≈
nearly deterministic. Collapsing entropy too fast on a **large Discrete** means the
agent picks one catalog index forever and stops learning alternatives.

### Entropy coefficient (ent_coef)

A scalar weight in the PPO loss. It adds an **entropy bonus**: an extra term that
*rewards* keeping entropy higher (exploration). It is not a game reward from the
environment — only a training regularizer. Stock **Stable-Baselines3** often uses
`ent_coef=0`; we use a small positive value because our Discrete is large.

### Stable-Baselines3 (SB3)

Popular PyTorch reinforcement-learning library. Provides PPO, vectorized environments,
checkpoint zips, **VecNormalize**, etc.

### sb3-contrib

Companion package to **Stable-Baselines3** with extra algorithms. We use
**MaskablePPO** from here.

### Maskable Proximal Policy Optimization (MaskablePPO)

PPO that takes a boolean **action mask** so illegal Discrete indices cannot be sampled
and are ignored in the policy loss.

### Vectorized environment (vec-env)

SB3 runs many environment copies in parallel (`SubprocVecEnv`, `DummyVecEnv`) so one
PPO update sees a bigger batch of steps.

### VecNormalize

An SB3 **wrapper** around a vec-env that tracks running mean/variance and can rescale:

| Knob | Our setting |
|------|-------------|
| **Normalize observations** (`norm_obs`) | **Off** — we keep packed scales / embeddings as designed. |
| **Normalize rewards** (`norm_reward`) | **On** during **train** — divides rewards by a running std so sparse ±1 / +4.75 signals stay in a calmer range for PPO. |
| During **eval** | Usually `training=False` so stats freeze and reward norm does not keep adapting. |

Stats are saved beside the checkpoint (`*_vecnormalize.pkl`). A trial with scenario
`norm_reward=False` did not help openings and was reverted — see
[`PPO_LEARNING_DEBUG.md`](PPO_LEARNING_DEBUG.md).

### Behavioral cloning (BC)

Supervised imitation: fit a policy to match expert actions from a dataset (our
Lookahead dumps → clone → seed zip) before or instead of RL from rewards.

---

## This project

### Menu family (H1–H8, H1e)

Which kind of coach menu is up this step (open regular player action, claim, replace,
keep/reroll, …). Kotlin stamps it as `menuFamily` (enum type `AiPolicyHead` for now).
Each family owns a **band** in the gym Discrete.

**Why families exist:** the engine never offers “every possible move at once.” A claim
window is not mixed with open-field Run/Mark/Throw; keep/reroll is not mixed with Ball
Guard; and so on. We carve the catalog into **menu families** that match those real
menus, so each band only needs the axes that menu uses (e.g. H1 = actor×dest, H2 =
challenge type). Without that split you’d pretend any complete move could appear beside
any other and the Discrete would explode (or you’d fall back to anonymous legal-row
pads). Families = game structure → smaller, typed move spaces.

### Band

Non-overlapping index range inside `Discrete(GYM_CATALOG_N)` for one **menu family**
(e.g. H1 geometry `[0, 1650)`). Layout: Kotlin `AiPolicyHeadAxes`.

### Complete move

One full legal choice the Discrete indexes (e.g. actor×dest), not a partial factor.

### Catalog

Fixed list of complete-move slots (`GYM_CATALOG_N = 1870`). Live legality = hard mask
over that list.

### Observation (obs) — harness

Gym `Dict` the net sees (board / hand / train glue). Sliced from Kotlin’s packed
vector.

### Pack / packed vector

Kotlin’s flat float encoding of game-state observation for HTTP/ONNX. Python **slices**
it into Dict keys. Field truth = Kotlin DTOs.

### Schema version

Integer versioning pack + gym Dict + action contract together. Bump ⇒ re-clone /
retrain / re-export.

### Feature extractor

Our `GridironFeaturesExtractor`: per-cell **embeddings** + pitch **CNN** + non-pitch
MLP path → one float vector that **Stable-Baselines3 (SB3)** feeds the policy/value
heads.

**Feature dimension (`features_dim`):** SB3’s name for the **length of that vector**
(how many floats). Ours is **512** (`_PROJECTED_FEATURES`). Not a separate tensor —
just the width of the extractor output.

### Sidecar

Extra features aligned with moves or rows (e.g. a future catalog×F table). Not the
action index; not soft-mask (bias-only).

### Hard mask

Boolean length `GYM_CATALOG_N`: illegal catalog cells cannot be sampled.

### Soft-mask

Train-only logit **tilt** toward server-flagged preferred catalog cells. Raises how
often those cells are tried (**exposure**). Not a reward and not “this action is
correct.” Strength is a live policy attribute (not packed into the observation Box).

### Pick-one

Kotlin `AiCatalogPickOne`: when several engine rows share one catalog cell, harness
`legalRows` keep one so the model sees no collision (~2.6% of steps).

### Resolve

Map sampled catalog index → harness row → `legalActionId` for submit.

### Gather

Interim spatial bind: score geometry catalog cells using **CNN** features at the move’s
destination (and actor) squares. Not join-score; revisit later (Deferred D0b).

### Join-score (retired)

Schema 16–25: action = index into a padded list of anonymous legal rows; policy scored
each row. Deleted in schema 26. Do not revive.

### Factor MultiDiscrete (retired)

Schema ≤15 (and a bad overnight-26 detour): sample independent axes and assemble a
move. Illegal combos / fuzz. Replaced by complete-move catalogs.

### Drill / scenario

Scripted `TrainingScenario` episode for curriculum (vs a full random match).

### Opening

Graded early decision(s) a drill cares about (often first submit / expected move).

### PASS / US / THEM

Curriculum window outcomes / grades in harness rewards — not soft-mask.

### Blind spot

Arena finding: model’s choice loses a fair shared-dice fork vs an advisor
([`BLINDSPOTS.md`](BLINDSPOTS.md)).

### Markov fact vs derived label (our jargon)

| Term | Meaning |
|------|---------|
| **Markov fact** | History or engine state the feedforward net cannot see from the board alone (e.g. turn-action log). Pack it so the observation is enough. |
| **Derived label** | Precomputed rules answer (`can-solve`, eligibility hints). Prefer learning from board + log + reward until overnight evidence says otherwise. |
