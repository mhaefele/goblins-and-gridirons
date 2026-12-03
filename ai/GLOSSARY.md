# AI glossary (this project)

Plain-language meanings for terms in our training docs and code comments.
Written for readers who are **not** machine-learning engineers and may be new to
this repo. Deeper strategy: [`PPO_STRATEGY.md`](PPO_STRATEGY.md). Soft-mask contract:
[`ACTION_SAMPLING.md`](ACTION_SAMPLING.md).

**Rule for this file:** expand an acronym the first time it appears
(**words (ACRONYM)**). Do not use an acronym before its definition.

Two sections:

1. **Broad tech** — ideas from machine learning / libraries in general  
2. **This project** — how Goblins & Gridirons trains a computer coach

---

## Broad tech

### Agent

The “decision maker” being trained — here, the neural network that picks moves.

### Environment

The world the agent acts in. For us: a Goblins & Gridirons match (or a short training
**drill**) running on the game server. The agent sees a snapshot, picks a move, the
game advances, and a **reward** number comes back.

### Reward

A score signal after an action (or at the end of a game/drill): “that went well” /
“that went badly.” Training tries to make the agent earn more reward over time.
Not the same as the game’s victory points, though we often *derive* reward from scores
and win/loss.

### Return

Total reward over a stretch of time (a whole game or drill), usually with later rewards
slightly discounted. The agent is trained to increase expected return.

### Machine learning (ML)

Programs that **adjust internal numbers (weights)** from examples or trial-and-error,
instead of only following hand-written if/else rules.

### Supervised learning

Train by showing input → correct output pairs (e.g. “in this position the expert chose
move 42”). **Behavioral cloning** is supervised learning.

### Reinforcement learning (RL)

Train by trial and error: the **agent** acts in an **environment**, gets **rewards**,
and updates its **policy** to earn more **return**. No one has to label every correct
move; the score signal does the teaching (slowly).

### Neural network

A stack of simple math layers with adjustable **weights**. Data goes in one end; scores
or choices come out the other. **Training** nudges the weights so outputs get better.

A **forward pass** = one run of input through the network to get an output (no learning
in that step — learning is the weight update afterward).

### Weight / parameter

A number inside the network that training is allowed to change. Millions of them, as a
group, *are* the model.

### Tensor

A multi-dimensional array of numbers (a vector, a matrix, a 3-D block, …). Neural nets
eat and produce tensors. You do not need the linear-algebra details to read our docs.

### PyTorch

A popular open-source library (Python) for building and training neural networks. Our
model code is written in PyTorch. The training framework we use on top of it is
**Stable-Baselines3** (defined later).

### Embedding

A **learned lookup table**: take a small integer label (e.g. “terrain type 3”, “player
#7”) and replace it with a short list of floats the network can mix with other inputs.
Not an acronym — we write **embedding**, not “emb.”

### Convolutional neural network (CNN)

A neural net that slides small filters over a **grid** (like an image or a game board)
so nearby cells influence each other. Good for “what’s happening in this neighborhood
of the pitch?”

**In this project:** each pitch square starts as an embedding; stacked convolutions
build a richer **feature map** (a 3-D block of numbers over the board). That map is how
the net “sees” geometry.

### Feature map

The CNN’s spatial picture of the board: numbers arranged like the pitch (with several
channels of info per square), before we squash or read specific squares.

### Global average pooling (GAP)

Turn a whole feature map into **one** summary vector by averaging every square’s
channels. Useful for “how good is this position overall?” (**value**). Bad as the only
way to answer “what about *this* destination square?” — that needs looking at named
squares (**gather**, in the project section).

### Feedforward network

A net with **no memory of previous turns**: each decision uses only the current input.
If something important already happened this turn and is not in the input, the net
cannot know it. Opposite of a recurrent network.

### Recurrent neural network (RNN)

A net that keeps a **hidden state** from step to step (a short-term memory).
**Long short-term memory (LSTM)** is a common flavor. We do **not** use these today, so
anything the coach must remember has to be written into the current observation.

### Markov / Markov property

Named after mathematician **Andrey Markov**. A process is Markov if the future depends
only on the **present**, not on a secret history.

In **reinforcement learning (RL)**, that means: the current **observation** should
contain everything needed to choose well. If the real game still depends on earlier
events that are not in the observation, the setup is incomplete for a feedforward agent.

### Observation

What the agent is allowed to see **this step** before choosing a move (board, hand,
scores, … — encoded as numbers). In theory a perfect observation equals the full game
state; in practice we send a compact view.

### Action

One legal choice the agent submits (in our game: pick a concrete legal move, then the
server applies it).

### Action space

The set of actions the training library knows how to sample. Common Gym shapes:

| Name | Plain meaning |
|------|----------------|
| **Discrete(N)** | Pick **one** integer from `0` to `N-1`. Each integer stands for a labeled choice. |
| **MultiDiscrete** | Pick several integers at once (e.g. “which player” *and* “which square” separately). |

**Is 1870 “large”?** It depends what you compare to:

| Scale | Example | Feel |
|------:|---------|------|
| Tiny | 2–6 (yes/no, keep/reroll, face order) | Easy to try every option |
| Small | ~10–50 (our H7 bonus menu is 13) | Softmax usually fine with stock knobs |
| **Ours (catalog)** | **1870** | One flat list of complete moves — big enough that entropy can collapse onto a few favorites and ignore the rest; we keep a little **entropy** pressure |
| Huge | tens of thousands–millions | Usually a design smell (factor products, pad-everything); we avoided that with menu families |

So 1870 is **large for a single Discrete policy head**, not large like “impossible to store.” The pain is learning: every step the net scores all 1870 logits even though only a handful are legal.

### Softmax

Math that turns a list of raw scores into **probabilities** that sum to 1 (higher score
→ more likely to be picked).

### Logit

The **raw score** for one action *before* softmax. Training nudges logits up/down; the
mask and soft-mask also add to logits.

### Policy

The agent’s “how I choose”: observation in → probabilities over actions out. Sampling
(or taking the best) yields the move we submit.

### Value function

A second prediction from the same (or shared) network: “how good is this situation?”
(expected future **return**). Helps training figure out whether a reward was a pleasant
surprise or a disappointment.

### Critic

Another name for the **value function** when it sits beside a policy.

### Actor–critic

A training setup with two jobs:

| Role | Job |
|------|-----|
| **Actor** | The **policy** — picks moves. |
| **Critic** | The **value function** — judges situations so we know if a result was better/worse than expected. |

### Advantage

“Was this action better or worse than the critic expected?” Positive → make that action
more likely next time; negative → less likely.

### Generalized Advantage Estimation (GAE)

A standard recipe for computing advantages from a sequence of rewards and critic scores.
Knobs: how much to discount the future (`gamma`), how to blend short- vs long-term
signals (`gae_lambda`). You can treat it as “the usual way libraries estimate advantage.”

### On-policy

Training that learns from moves the **current** policy actually took (not from an old
saved expert dataset alone). **Proximal Policy Optimization** is on-policy.

### Proximal Policy Optimization (PPO)

A widely used **reinforcement learning** training method: play some games with the
current policy, estimate advantages, then update weights carefully so the new policy
does not jump too far from the old one in one step.

### Clip (PPO)

PPO limits how much credit an update can take when the new policy’s probability for the
taken action differs a lot from the old policy’s (the **policy ratio**
`new_prob / old_prob`). Ratios outside a band around 1.0 (commonly ±20%) get
**clipped** — no extra push. That keeps one lucky batch from destroying a trained
policy overnight.

**Clip fraction** = what share of the batch hit that limit. Persistently high ≈ updates
are fighting the safety rail (often unhealthy training).

### Approximate Kullback–Leibler divergence (approx_kl)

A number for “how much did the policy’s behavior change this update?” Large ≈ an
aggressive step. Our training health checks watch it. (You do not need the information-
theory derivation.)

### Entropy (policy)

How spread-out the action probabilities are. High ≈ still exploring many moves; low ≈
almost always the same move. On a **large Discrete**, entropy collapsing too fast means
the agent freezes on one catalog slot and stops trying alternatives.

### Entropy coefficient (ent_coef)

A training knob: add an extra term that **pays the optimizer** (not the game) for
keeping entropy higher — an **entropy bonus** = exploration pressure inside the loss.
Stock **Stable-Baselines3** often sets this to `0`; we use a small positive value
because we have so many catalog slots.

### Loss

The training objective number being minimized each update (how wrong the policy/value
predictions were, plus regularizers like entropy). Lower is the optimizer’s goal; it is
not shown to the player.

### Stable-Baselines3 (SB3)

A widely used Python library for **reinforcement learning**, built on **PyTorch**. It
owns the training loop, saving/loading model files, parallel environments, and helpers
like **VecNormalize**. We write the game-specific bits; SB3 runs PPO.

### sb3-contrib

Add-on package next to **Stable-Baselines3** with extra algorithms. We use
**MaskablePPO** from it.

### Maskable Proximal Policy Optimization (MaskablePPO)

**PPO** with an **action mask**: illegal choices are blocked so the agent cannot sample
or learn as if it picked them.

### Gym / Gymnasium

The standard Python API for “environment”: `reset`, `step`, observation/action spaces.
(**Gymnasium** is the maintained fork of OpenAI Gym.) Our training env speaks this API
so SB3 can drive it.

### Vectorized environment (vec-env)

Run many matches/drills **in parallel** so one training update sees more experience.
SB3 types include `SubprocVecEnv` (separate processes) and `DummyVecEnv` (same process).

### VecNormalize

An SB3 wrapper that tracks running averages and can rescale numbers:

| Setting | What it does here |
|---------|-------------------|
| Normalize observations (`norm_obs`) | **Off** (see below). |
| Normalize rewards (`norm_reward`) | **On** while training — shrinks wild reward magnitudes so updates stay calm. |
| Eval / not training | Freeze stats; stop adapting the reward scale. |

**If we turned observation normalize on:** for each observation number, SB3 would keep
a running mean and standard deviation across training and replace values with roughly
`(x - mean) / std` (often clipped). That helps when raw inputs are wild continuous
sensors that drift (classic robotics).

**Why we leave it off:** our observation is mostly **codes and small counts** we chose
on purpose (enum ordinals, 0/1 flags, roster indexes, steps-to-ball). The **feature
extractor** then embeddings/scales them deliberately. Auto-normalizing would treat
“player index 7” like a drifting sensor and slowly recenter it — fighting that design.
Rewards are the chaotic magnitude; the board encoding is not.

A side file (`*_vecnormalize.pkl`) stores running stats next to the model. We tried
turning **reward** normalize off for drills; it did not fix stuck openings and was
reverted ([`archive/PPO_LEARNING_DEBUG-loose-ball-run.md`](../archive/PPO_LEARNING_DEBUG-loose-ball-run.md)).

### Checkpoint / zip

Saved trained weights (SB3 writes a `.zip`). Resume training or export from that file.
A schema/architecture change usually makes old zips unloadable.

### Behavioral cloning (BC)

Copy an expert: show many “situation → move the expert picked” examples and fit the
network to imitate them (**supervised learning**). We use Lookahead dumps to build a
**seed** model, then improve with **reinforcement learning**.

### ONNX

**Open Neural Network Exchange** — a portable file format for trained models so another
runtime (our Kotlin game server) can run them without Python. Product “computer
opponent” seats load ONNX.

---

## This project

### Harness

The Python training/eval loop that talks to the Kotlin game over HTTP: create a match,
read a step, pick a move, submit, compute reward, repeat. Not the rules engine itself.

### Kotlin / game server

The real Goblins & Gridirons rules and match engine (backend). It is the source of truth
for what is legal and what the board is. Python does not re-implement eligibility.

### Drill / scenario / curriculum

A **drill** (also **scenario**) is a short, scripted training episode (e.g. “practice
scoring this touchdown setup”), not a full random match. **Curriculum** = the ordered
plan of which drills to train, at what difficulty, and when to unlock the next phase.

### Opening

The early decision(s) a drill grades hardest (often the first important click — e.g.
which square to run to). We track whether the policy puts high probability on the
expected opening move.

### PASS / US / THEM

Labels for how a drill window ended from the training coach’s point of view (success /
failure flavors). Used in rewards and reports — **not** the same as soft-mask.

### Blind spot

A measured failure: in a fair comparison, an advisor (e.g. Lookahead) chose differently
and scored better under the same dice ([`BLINDSPOTS.md`](BLINDSPOTS.md)).

### Menu family (H1–H8, H1e)

Which **kind of coach menu** is open right now — e.g. “pick a normal player action on
the pitch,” “claim a challenge card,” “keep or reroll this dice,” “place the ball after
Ball Guard,” and so on. The server sends this as `menuFamily` on each step (the Kotlin
enum type is still named `AiPolicyHead` for historical reasons).

**Why families exist:** the real game never dumps every possible move into one giant
list at once. Challenge claiming is a different screen from open-field Run/Mark/Throw;
dice keep/reroll is different from Ball Guard; and so on. We split the agent’s huge
list of imaginable moves into **families that match those real menus**. Each family
only needs the questions that menu asks (e.g. “which player and which square?” vs
“which challenge type?”).

If we ignored that structure and pretended any move could appear next to any other, the
list of combinations would explode — or we’d hide behind anonymous “row 17 of this
step’s legal list” indexes. Families keep the action list **smaller and typed** because
they follow how the game is actually structured.

### Band

A reserved block of integer indexes inside the big Discrete list, one block per **menu
family** (e.g. geometry moves occupy indexes `0..1649`). Layout is defined in Kotlin
`AiPolicyHeadAxes`. When family H2 is live, only the H2 band can be legal.

### Complete move

One **whole** choice the coach could click — e.g. “player 3 runs to square X” — not a
half-choice like “pick a player” with “pick a square” left for later. Our Discrete
indexes complete moves.

### Catalog

The fixed master list of complete-move slots the training library always sees
(`GYM_CATALOG_N = 1870` entries). Most are illegal on any given step; a **hard mask**
marks which ones are allowed *right now*.

### Observation (obs) — in the harness

The Dict of number-arrays Python builds for the network each step (pitch, benches,
hand, …). Built by **slicing** the server’s packed vector.

### Pack / packed vector

The server’s compact “everything for this step as one long list of numbers” encoding
(for speed and a stable contract). Python cuts that list into named pieces (pitch vs
hand vs …). What each position means is owned by Kotlin data types, not reinvented in
Python.

**Why people say “floats” when most fields are whole numbers:** the wire type is a
**float array** (one homogeneous tensor type for HTTP/ONNX/SB3). Almost every slot is
still an integer meaning — enum ordinal, 0/1 flag, roster index, chebyshev steps to the
ball, scores — stored as `3.0` instead of `3`. A few are scaled fractions later in the
**feature extractor** (e.g. move allowance `/10`). So: **integer semantics, float
storage**, not “the board is full of continuous measurements.”

### Schema version

An integer stamped on the contract: “this packing + this observation layout + this
action list.” Change the contract → bump the number → old saved models and exports
must be rebuilt.

### Feature extractor

Our code (`GridironFeaturesExtractor`) that turns the observation Dict into **one**
float vector the rest of SB3 expects: embeddings per square, pitch **CNN**, other
non-pitch inputs, then a linear layer.

**Feature dimension (`features_dim`):** how **long** that vector is (ours: **512**
floats). Just the width of the extractor output — not a second object.

### Sidecar

Optional extra numbers attached beside moves or rows (ideas for later: “does this move
advance challenge card 2?”). Separate from the action index itself. Soft-mask is
*not* a sidecar feature — it only tilts sampling.

### Hard mask

For each of the 1870 catalog slots: allowed or not on this step. Illegal slots cannot
be chosen.

### Soft-mask

During **training only**, gently boost the logits of moves the curriculum marked
“please look at these” (including some intentional failures). That raises how often
they get tried (**exposure**). It does **not** mean “this move is correct” or pay
reward. Eval usually turns the boost off to see unaided skill.

### Pick-one

Sometimes the engine could offer two slightly different moves that share the same
catalog slot (e.g. with/without a bonus card). For the AI we **collapse** to one row
on the server (`AiCatalogPickOne`) so the model always sees one id per slot (~2.6% of
steps hide a twin). Humans can still see the full GUI list.

### Resolve

After the network picks a catalog index: look up that row in the step’s legal list and
read the real move id to submit to the server.

### Gather

How we score pitch moves today: read the **CNN** feature map at the squares the move
names (especially the destination, plus the actor), and use that to set that catalog
slot’s logit. Interim approach; we may replace it later. Not the same as retired
join-score.

### Join-score (retired)

Old design: treat “row 5 in this step’s padded legal list” as the action, and score
each anonymous row. Removed in schema 26. Do not bring back.

### Factor MultiDiscrete (retired)

Old design: sample “which player?” and “which square?” and other axes **separately**,
then glue them into a move. Produced nonsense combinations. Replaced by **complete
move** catalogs.

### Lookahead

Our strong search-based computer coach used as an expert / advisor (not the neural
policy). Expert dumps record what Lookahead chose.

### Markov fact vs derived label (our jargon)

| Term | Meaning |
|------|---------|
| **Markov fact** | Something that already happened (or exists in the engine) that a feedforward net **cannot see** from the board picture alone — e.g. “we already took two Run actions this turn.” Put it in the observation so the agent is not amnesiac. |
| **Derived label** | A precomputed “answer key” from the rules (e.g. “this challenge is solvable now”). Convenient, but the agent might learn the same thing from board + history + rewards. We add these only when evidence says learning them from scratch is too hard. |
