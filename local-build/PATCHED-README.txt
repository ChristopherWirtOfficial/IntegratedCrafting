This is NOT the official Integrated Crafting jar. It is integratedcrafting-1.21.1-neoforge-1.8.2 with a
local patch to the crafting planner, built 2026-12-16 (fifth build) for one ATM10 To the Sky instance.

Changed: org/cyclops/integratedcrafting/core/CraftingHelpers.class
         org/cyclops/integratedcrafting/core/CraftingJobHandler*.class
         org/cyclops/integratedcrafting/core/RecipeIndexDefault.class
         org/cyclops/integratedcrafting/core/network/CraftingNetwork.class
Added:   org/cyclops/integratedcrafting/core/CraftingHelpers$ExtractionMemorySnapshot.class
         org/cyclops/integratedcrafting/core/ReturnedInputs.class
         org/cyclops/integratedcrafting/core/SharedAmountStorage*.class
         org/cyclops/integratedcrafting/core/CompactingDrawers*.class

What the patch does to the planner:
1. A recipe that is tried and then found not to work no longer leaves its stock reservations behind
   for the recipes tried after it.
2. When one alternative for an input leads back to something already being crafted, the other
   alternatives for that input are still tried.
3. An item input that leaves itself behind when crafted with (a catalyst, a tool) counts as reusable,
   also in recipes that are read automatically from a machine.
4. The requested item itself counts as "being crafted", so a route cannot craft it in order to craft it.
5. Jobs that were planned for an abandoned route are removed before the plan is scheduled.
6. When ingredients are missing, that is what is reported, instead of a recursive recipe that was run
   into while looking for more of them. Of several recipes that are missing ingredients, the one that
   found most of its ingredients in storage is the one shown.
7. An input of the kind in 3 that wears down is matched on its item only, so that a used one is
   still recognised and one item keeps being used until it breaks.
8. A job no longer stays pending forever when the inputs it holds are copies of one item that differ
   (a named item next to a plain one, a written variable card next to a blank one).
9. A pending job that can not start because its buffer lacks inputs is shown as waiting for
   ingredients instead of for its interface.
10. A variable card that something was written to is never used as a crafting ingredient.
11. Working out the jobs for a request has a time limit: half a second on the server thread (where a
    longer calculation freezes the game), 20 seconds elsewhere (the storage terminal's crafting plans).
    A request that hits it is not started; the terminal says it gave up, and the log says what for.
12. A job that was short of ingredients when it was scheduled looks in storage again, once a second, as soon
    as no other job has to deliver to it. Before, it waited forever, and every job that needed it did too.
    It only takes ingredients when there is enough for at least one craft.
13. A compacting drawer of Functional Storage holds one amount and shows it as nuggets, ingots and blocks at
    the same time. A plan now counts that amount once: what it takes as blocks is no longer there as ingots.
    Storage terminals still list every form, as each of them can be taken out.
14. When several recipes make the same item, the one whose crafting interface has the highest priority is tried
    first. Before, a priority only chose between interfaces with the very same recipe; between different
    recipes it was whichever interface had joined the network first. Equal priorities behave as before.

Source: branch pack/atm10-to-the-sky of a fork of https://github.com/CyclopsMC/IntegratedCrafting,
which is tag 1.21.1-1.8.2 plus one commit per change above. Each change also has a branch of its own
that starts from upstream's master-1.21-lts, except 11 and 13, whose branches start from this one.
Do not report problems with this jar to the mod's authors without saying that it is patched.
