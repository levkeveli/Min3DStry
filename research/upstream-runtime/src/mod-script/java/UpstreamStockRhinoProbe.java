import java.net.URI;
import java.util.Locale;

import arc.graphics.Color;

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
                    const collation = 'a'.localeCompare('b') < 0;
                    const java = Packages.arc.graphics.Color.white.r;
                    return [sum, unicode, collation, java].join('|');
                })()
                """, "scripted-mod.js", 1));
            if (!result.equals("30|true|true|" + (int)Color.white.r)) {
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
            checkCollation(context, scope, new Locale("sv", "SE", "M3DS"), "'z'.localeCompare('\\u00e5')", -1);
            checkCollation(context, scope, new Locale("tr"), "'h'.localeCompare('\\u0131')", -1);
            checkCollation(context, scope, new Locale("ja"), "'\\u3042'.localeCompare('\\u3044')", -1);
            checkCollation(context, scope, new Locale("th"), "'\\u0e01'.localeCompare('\\u0e02')", -1);
            checkCollation(context, scope, Locale.ENGLISH, "'\\u00e9'.localeCompare('e\\u0301')", 0);
            System.out.println("UPSTREAM_STOCK_RHINO interpreter=ok module=ok unicode=ok java=ok proxy=ok slots=thread-safe collation=ok");
        } finally {
            Context.exit();
        }
    }

    private static void checkCollation(Context context, rhino.Scriptable scope, Locale locale,
                                       String script, int expected) {
        context.setLocale(locale);
        int result = (int)Context.toNumber(context.evaluateString(scope, script, "collation.js", 1));
        if (Integer.signum(result) != expected) throw new AssertionError("Collation for " + locale + ": " + result);
    }
}
