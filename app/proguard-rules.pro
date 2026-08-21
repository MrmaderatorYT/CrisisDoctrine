# R8 rules for the release build.
#
# Only two things in this app are not visible to static analysis, and both would fail silently
# rather than loudly if R8 touched them — which is why each has a rule and a reason here.

# ---------------------------------------------------------------------------
# 1. Enum constant names are the save format.
#
# CampaignCodec writes Enum.name() into the save file and reads it back with valueOf(). If R8
# renames a constant, every existing campaign becomes unreadable in exactly one direction: the
# save still parses, the valueOf throws, and the field falls back to a default. A player would
# see their difficulty, posture and doctrines quietly reset rather than an error.
#
# The AGP default keeps values()/valueOf() but not the constant names, so this is not redundant.
-keepclassmembers enum com.ccs.crisisdoctrine.model.** {
    <fields>;
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

# ---------------------------------------------------------------------------
# 2. Custom Views are inflated from XML by name.
#
# RegionMapView, MapGlyphView and PeekRecyclerView appear only in layout files, so nothing in the
# bytecode references their (Context, AttributeSet) constructor. Without this the inflater throws
# ClassNotFoundException at runtime on the first screen that uses them.
-keep public class * extends android.view.View {
    public <init>(android.content.Context);
    public <init>(android.content.Context, android.util.AttributeSet);
    public <init>(android.content.Context, android.util.AttributeSet, int);
}

# Keep the line numbers in a crash report meaningful; the mapping file translates the rest.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
