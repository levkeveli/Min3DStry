import java.net.URI;

import rhino.Context;
import rhino.ContextFactory;
import rhino.ImporterTopLevel;
import rhino.ScriptRuntime;
import rhino.module.ModuleScript;
import rhino.module.RequireBuilder;

/** Verifies the interpreter and Java bridge in the official v160.8 server JAR. */
public final class UpstreamStockRhinoProbe {
    public static void main(String[] args) {
        var factory = new ContextFactory() {
            @Override
            protected boolean hasFeature(Context context, int feature) {
                return feature == Context.FEATURE_THREAD_SAFE_OBJECTS || super.hasFeature(context, feature);
            }
        };
        Context context = factory.enterContext();
        try {
            context.setOptimizationLevel(-1);
            var scope = new ImporterTopLevel(context);
            new RequireBuilder()
                .setModuleScriptProvider((ctx, name, uri, base, paths) -> {
                    if (!name.equals("math")) return null;
                    var code = ctx.compileString("exports.square = value => value * value;", "math.js", 1);
                    return new ModuleScript(code, URI.create("fixture:/math.js"), URI.create("fixture:/"));
                })
                .setSandboxed(true)
                .createRequire(context, scope)
                .install(scope);
            var result = Context.toString(context.evaluateString(scope, """
                (() => {
                    const math = require('math');
                    const sum = [1, 2, 3, 4].map(math.square).reduce((a, b) => a + b, 0);
                    const unicode = 'e\\u0301'.normalize('NFC') === '\\u00e9'
                        && '\\u00e9'.normalize('NFD') === 'e\\u0301'
                        && '\\ufb03'.normalize('NFKC') === 'ffi'
                        && '\\ufb03\\u00e9'.normalize('NFKD') === 'ffie\\u0301'
                        && '\\u1100\\u1161'.normalize('NFC') === '\\uac00'
                        && '\\ud87e\\udc68'.normalize('NFD') === '\\u36fc'
                        && 'a\\u0301\\u0323'.normalize('NFD') === 'a\\u0323\\u0301';
                    const collation = 'a'.localeCompare('b', 'en') < 0;
                    const java = Packages.arc.graphics.Color.white.r;
                    return [sum, unicode, collation, java].join('|');
                })()
                """, "scripted-mod.js", 1));
            if (!result.equals("30|true|true|1")) {
                throw new AssertionError("Unexpected stock Rhino result: " + result);
            }
            Object callback = context.evaluateString(scope,
                "var callbacks = 0; () => { callbacks++; }", "callback.js", 1);
            ScriptRuntime.doTopCall((ctx, topScope, receiver, arguments) -> {
                ((Runnable)Context.jsToJava(callback, Runnable.class)).run();
                return null;
            }, context, scope, scope, new Object[0], false);
            Object calls = context.evaluateString(scope, "callbacks", "callback.js", 1);
            if (Context.toNumber(calls) != 1) throw new AssertionError("Stock Java callback did not run");
            System.out.println("UPSTREAM_STOCK_RHINO interpreter=ok module=ok unicode=ok java=ok proxy=ok slots=thread-safe");
        } finally {
            Context.exit();
        }
    }
}
