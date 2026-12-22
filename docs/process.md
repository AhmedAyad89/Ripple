# How a milestone is run

All milestones so far are done; what is open is in [plan.md](plan.md). A milestone goes through these steps, in order. The
coordinator is the Claude in the project chat: it starts every agent, each in its own thread. All agents run on Opus 5.6.

1. **Build.** One milestone agent builds the whole milestone.
2. **Code review, for every pull request.** A fresh agent reviews it. Fix agents handle the findings, and a deciding
   agent settles any that are uncertain. Repeat until clean, for two rounds at most; what is left then goes to Ahmed.
3. **Merge.** When the review is clean and the checks pass, before the next pull request is reviewed.
4. **Two reviews, side by side.** Big picture and product owner, once, when the whole milestone is merged.
5. **Cleanup.** Threads fix what those two found. Their pull requests go through steps 2 and 3 too, but not step 4.
   The milestone is then closed in [plan.md](plan.md), as described at the end of this page.
6. **Go or wait.** The product owner says whether the next milestone starts now or needs Ahmed first.

## Who does what

| Role | Responsible for | Must not |
| --- | --- | --- |
| Coordinator | Starting each step, passing on findings, merging, bringing Ahmed what needs him | Skip a step, or merge with open findings or failing checks |
| Milestone agent | The milestone and its tests, checking the work of any subagents it uses, updating the docs for the next agent | Merge, or review its own work in place of step 2 |
| Code reviewer | Finding bugs, broken [rules](rules.md) and missing tests | Fix what it finds |
| Fix agent | The findings it is given | Add anything else |
| Deciding agent | Settling an uncertain finding, with the reason | Make product choices |
| Big picture reviewer | The design, rules, docs and CLAUDE.md: what can be simpler, tech debt, stale or needless text | Go into implementation detail |
| Product owner | Whether this serves what Ahmed wants from Ripple; features, screens or options that are dead weight; small product choices; go or wait | Make a choice that is Ahmed's |

The coordinator can't reach GitHub, so it merges by asking a thread that can.

## Who decides

- **Agents:** technical choices within the design and the rules.
- **Product owner:** small product choices, meaning easy to reverse and within the approved
  [concept](https://claude.ai/artifact/FtvHvjjh29NmXAyaHcj7Xk).
- **Ahmed:** adding or dropping a feature, changing a principle or a rule, and anything hard to undo. He also does the
  checks that need his phone.

If a question for Ahmed blocks the work, that work waits for him. If not, pick the sensible option, carry on and
write the question down.

## Where it is written down

In [plan.md](plan.md), under the milestone it belongs to, in one line each:

- **Decided by Ahmed:** his answers. Agents don't change these.
- **Decided:** product choices made without Ahmed, with the reason.
- **For Ahmed:** open questions, with what was assumed meanwhile, and phone checks. Delete each once he has answered.

**When a milestone is closed**, shorten it to its results, what Ahmed decided, his open questions and the phone checks he
has not done. A decision made without him that still matters moves to the design document it belongs to. Delete the rest;
git keeps it.

Add these lists only when there is something to put in them. A decision that changes a rule, the architecture or a
design document is also corrected there. Technical choices go in the pull request description. This repository is
public, so keep anything about Ahmed's health out of all of these.
