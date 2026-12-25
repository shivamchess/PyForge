# Keep Chaquopy runtime callback sinks invoked from Python via reflection
-keep class dev.pyforge.ide.core.python.PythonCallbackSink { public *; }
-keep class dev.pyforge.ide.core.python.PipLogSink { public *; }
-keep interface dev.pyforge.ide.core.python.AndroidBridgeGateway { public *; }
-keep class dev.pyforge.ide.core.bridge.AndroidBridgeHost { public *; }
-keep class com.chaquo.python.** { *; }
