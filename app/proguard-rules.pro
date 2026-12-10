-keepattributes SourceFile,LineNumberTable,RuntimeVisibleAnnotations,AnnotationDefault
-renamesourcefileattribute SourceFile

# Room maps these fields by name in the generated code. Keep them so a
# shrunk release build still reads the local history database.
-keep class app.jianpao.data.RunEntity { *; }
-keep class app.jianpao.data.PointEntity { *; }
-keep class app.jianpao.track.TrackPoint { *; }
