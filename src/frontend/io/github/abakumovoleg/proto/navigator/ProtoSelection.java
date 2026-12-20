package io.github.abakumovoleg.proto.navigator;

import com.intellij.openapi.util.text.StringUtil;
import com.intellij.protobuf.lang.psi.PbFile;
import com.intellij.protobuf.lang.psi.PbOptionStatement;
import com.intellij.protobuf.lang.psi.PbServiceDefinition;
import com.intellij.protobuf.lang.psi.PbServiceMethod;
import com.intellij.psi.PsiElement;
import com.intellij.psi.PsiFile;
import com.intellij.psi.util.PsiTreeUtil;

record ProtoSelection(String Namespace, String ServiceName, String MethodName) {
    static ProtoSelection at(PsiFile file, int offset) {
        if (!(file instanceof PbFile proto)) {
            return null;
        }

        PsiElement element = proto.findElementAt(offset);
        if (element == null) {
            return null;
        }

        var service = PsiTreeUtil.getParentOfType(element, PbServiceDefinition.class);
        if (service == null || service.getName() == null) {
            return null;
        }

        var method = PsiTreeUtil.getParentOfType(element, PbServiceMethod.class);
        if (method != null && withinName(method.getNameIdentifier(), offset) && method.getName() != null) {
            return new ProtoSelection(namespace(proto), service.getName(), method.getName());
        }

        if (withinName(service.getNameIdentifier(), offset)) {
            return new ProtoSelection(namespace(proto), service.getName(), null);
        }
        return null;
    }

    private static boolean withinName(PsiElement identifier, int offset) {
        return identifier != null && identifier.getTextRange().containsOffset(offset);
    }

    static String namespace(PbFile file) {
        for (var option : PsiTreeUtil.getChildrenOfTypeAsList(file, PbOptionStatement.class)) {
            var expression = option.getOptionExpression();
            if (expression == null || expression.getOptionName() == null ||
                    !expression.getOptionName().textMatches("csharp_namespace") || expression.getStringValue() == null) {
                continue;
            }

            var namespace = new StringBuilder();
            for (var part : expression.getStringValue().getStringParts()) {
                var literal = part.getStringLiteral().getText();
                namespace.append(StringUtil.unescapeStringCharacters(StringUtil.unquoteString(literal)));
            }
            return namespace.toString();
        }

        var packageName = file.getPackageQualifiedName();
        return defaultNamespace(packageName == null ? "" : packageName.toString());
    }

    static String defaultNamespace(String packageName) {
        var result = new StringBuilder();
        boolean capitalize = true;
        for (int index = 0; index < packageName.length(); index++) {
            char current = packageName.charAt(index);
            if (current == '.') {
                result.append(current);
                capitalize = true;
            } else if (current == '_') {
                capitalize = true;
            } else {
                result.append(capitalize ? Character.toUpperCase(current) : current);
                capitalize = current >= '0' && current <= '9';
            }
        }
        if (packageName.startsWith("_") && !result.isEmpty() && Character.isDigit(result.charAt(0))) {
            result.insert(0, '_');
        }
        return result.toString();
    }
}
