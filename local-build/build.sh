#!/usr/bin/env bash
# Builds the locally patched Integrated Crafting jar without Gradle: compiles the changed planner classes
# against the game's own libraries and the installed Cyclops jars, runs the planner tests and the
# essence-chain rig against both the official and the patched classes, runs the patched planner on real item
# stacks with a crystal that wears down, and swaps the classes into a copy of
# the official jar. Needs JDK 21, python, and JUnit 4.12 + hamcrest-core 1.3 in ~/.m2.
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"; repo="$(dirname "$here")"; work="$here/work"
mods="$APPDATA/PrismLauncher/instances/All the Mods 10- To the Sky   ATM10SKY/minecraft/mods"
official="$here/original/integratedcrafting-1.21.1-neoforge-1.8.2.jar"
m2="$(cygpath -m "$HOME/.m2/repository")"
core="src/main/java/org/cyclops/integratedcrafting/core"
rm -rf "$work"; mkdir -p "$work/patched" "$work/tests" "$work/rig"
python -I "$here/rig/mkcp.py" "$work/cp.args" >/dev/null
deps="$(cygpath -m "$official");$(cygpath -m "$mods/integrateddynamics-1.21.1-neoforge-1.39.1.jar");$(cygpath -m "$mods/commoncapabilities-1.21.1-neoforge-2.11.6.jar");$(cygpath -m "$mods/cyclopscore-1.21.1-neoforge-1.30.2.jar");$(cygpath -m "$(ls "$mods"/Cucumber-1.21.1-*.jar | head -1)");$m2/junit/junit/4.12/junit-4.12.jar;$m2/org/hamcrest/hamcrest-core/1.3/hamcrest-core-1.3.jar"
cd "$work"
sed -E 's|^-cp "|-cp "rig;tests;'"$deps"';|' cp.args > official.args
sed -E 's|^-cp "|-cp "patched;rig;tests;'"$deps"';|' cp.args > patched.args
javac -proc:none --release 21 -encoding UTF-8 -Xlint:none -nowarn -g @official.args -d patched \
  "$(cygpath -w "$repo/$core/CraftingHelpers.java")" "$(cygpath -w "$repo/$core/ReturnedInputs.java")" \
  "$(cygpath -w "$repo/$core/CraftingJobHandler.java")" "$(cygpath -w "$repo/$core/CraftingCalculationLimit.java")" \
  "$(cygpath -w "$repo/$core/SharedAmountStorage.java")" "$(cygpath -w "$repo/$core/CompactingDrawers.java")" \
  "$(cygpath -w "$repo/$core/RecipeIndexDefault.java")" "$(cygpath -w "$repo/$core/network/CraftingNetwork.java")" \
  "$(cygpath -w "$repo/src/main/java/org/cyclops/integratedcrafting/api/crafting/CraftingCalculationLimitException.java")"
find "$repo/src/test/java" -name "*.java" -exec cygpath -w {} \; | sed 's/\\/\\\\/g' > tests.txt
javac -proc:none --release 21 -encoding UTF-8 -Xlint:none -nowarn @patched.args -d tests @tests.txt
javac -proc:none --release 21 -encoding UTF-8 -Xlint:none -nowarn @official.args -d rig \
  "$(cygpath -w "$here/rig/org/cyclops/integratedcrafting/core/EssenceChainRig.java")"
# This rig uses the patched classes and real item stacks, so it is kept apart from the one above
mkdir -p "$work/rig-items"
sed -E 's|^-cp "|-cp "patched;rig-items;tests;'"$deps"';|' cp.args > items.args
javac -proc:none --release 21 -encoding UTF-8 -Xlint:none -nowarn @items.args -d rig-items \
  "$(cygpath -w "$here/rig/org/cyclops/integratedcrafting/core/WornCrystalRig.java")" \
  "$(cygpath -w "$here/rig/org/cyclops/integratedcrafting/core/MixedVariantsRig.java")"
t=org.cyclops.integratedcrafting.core
suite="$t.TestCraftingHelpers $t.TestCaseJobCalculationBronzeDrillHead $t.TestCaseJobCalculationFluxedArmorPlating $t.TestCaseJobCalculationIronShovelRecursionAlternatives $t.TestCaseJobCalculationRedstoneComparator $t.TestCraftingHelpersInsertIngredients $t.TestCraftingJobHandler"
new="$t.TestCaseJobCalculationAbandonedRecipeReservations $t.TestCaseJobCalculationRecursionInputAlternatives $t.TestReturnedInputs $t.TestCaseJobCalculationSelfDependency $t.TestCaseJobCalculationAbandonedJobs $t.TestCaseJobCalculationMissingOverRecursion $t.TestReturnedInputsWear $t.TestCraftingHelpersMixedInstances $t.TestCraftingJobLastMissingIngredients $t.TestCraftingCalculationLimit $t.TestCraftingCalculationLimitInPlanner $t.TestCollectMissingIngredients $t.TestSharedAmountStorage $t.TestRecipeIndexPriority"
{
  echo "===== the mod's own tests, official planner"; java @official.args org.junit.runner.JUnitCore $suite | grep -E "^OK|^FAIL|Tests run" || true
  echo "===== the mod's own tests, patched planner";  java @patched.args  org.junit.runner.JUnitCore $suite | grep -E "^OK|^FAIL|Tests run" || true
  echo "===== the tests added with the fixes, patched planner"; java @patched.args org.junit.runner.JUnitCore $new | grep -E "^OK|^FAIL|Tests run" || true
  echo "===== essence chain, official planner"; java @official.args $t.EssenceChainRig
  echo "===== essence chain, patched planner";  java @patched.args  $t.EssenceChainRig
  echo "===== real item stacks and a crystal that wears down, patched planner"; java @items.args $t.WornCrystalRig 2>&1 | grep -v WARN
  echo "===== copies of one item that differ, and written variable cards, patched planner"; java @items.args $t.MixedVariantsRig 2>&1 | grep -v WARN
} > "$here/rig/last-run.txt" 2>&1
out="$work/integratedcrafting-1.21.1-neoforge-1.8.2.jar"
cp "$official" "$out"
cp "$here/PATCHED-README.txt" "$work/patched/PATCHED-README.txt"
(cd "$work/patched" && jar uf "$(cygpath -w "$out")" org PATCHED-README.txt)
cp "$out" "$here/integratedcrafting-1.21.1-neoforge-1.8.2-patched.jar"
echo "built: $here/integratedcrafting-1.21.1-neoforge-1.8.2-patched.jar"
grep -E "^=====|^OK|^FAIL|Tests run" "$here/rig/last-run.txt"
