import java.io.IOException;
import java.lang.classfile.Annotation;
import java.lang.classfile.AnnotationValue;
import java.lang.classfile.AttributedElement;
import java.lang.classfile.Attributes;
import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassModel;
import java.lang.classfile.MethodModel;
import java.lang.classfile.FieldModel;
import java.lang.classfile.attribute.SignatureAttribute;
import java.lang.reflect.AccessFlag;
import java.lang.classfile.attribute.RuntimeVisibleAnnotationsAttribute;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

/**
 * @author Jince
 * @date 2026/12/22
 * @description 用 JDK Class-File API 读取编译后的控制器映射，不加载或实例化插件类。
 */
public final class PluginRoutes {
    private static final String SPRING = "Lorg/springframework/web/bind/annotation/";

    /**
     * 将控制器路由和权限写入构建目录。
     *
     * @param arguments 类目录及结果文件路径
     * @throws IOException 读取类或写入路由失败
     */
    public static void main(String[] arguments) throws IOException {
        List<String> routes = new ArrayList<>();
        List<String> models = new ArrayList<>();
        try (Stream<Path> sources = Files.walk(Path.of(arguments[0]))) {
            for (Path file : sources.filter(path -> path.toString().endsWith(".class")).sorted().toList()) {
                ClassModel type = ClassFile.of().parse(file);
                collectFields(type, models);
                if (getAnnotations(type).stream().anyMatch(item -> item.className().equalsString(SPRING + "RestController;"))) {
                    collectRoutes(type, routes);
                }
            }
        }
        Files.write(Path.of(arguments[1]), routes);
        Files.write(Path.of(arguments[1]).resolveSibling("models.tsv"), models);
    }

    /**
     * 记录当前工程类型和字段签名，不初始化类或执行插件代码。
     *
     * @param type 编译后的类
     * @param models 类型描述输出
     */
    private static void collectFields(ClassModel type, List<String> models) {
        String name = type.thisClass().asInternalName();
        String parent = type.superclass().map(item -> item.asInternalName()).orElse("");
        models.add(name + "\tclass\t" + parent);
        for (FieldModel field : type.fields()) {
            if (field.flags().has(AccessFlag.ENUM)) {
                models.add(name + "\tenum\t" + field.fieldName().stringValue());
                continue;
            }
            List<String> annotations = getAnnotations(field).stream().map(item -> item.className().stringValue()).toList();
            if (field.flags().has(AccessFlag.STATIC) || field.flags().has(AccessFlag.SYNTHETIC)
                    || field.flags().has(AccessFlag.TRANSIENT) || annotations.contains("Lcom/fasterxml/jackson/annotation/JsonIgnore;")) {
                continue;
            }
            String signature = field.findAttribute(Attributes.signature()).map(SignatureAttribute::signature)
                    .orElse(field.fieldType()).stringValue();
            boolean required = annotations.stream().anyMatch(value ->
                    value.matches("Ljakarta/validation/constraints/(NotNull|NotEmpty|NotBlank);"));
            models.add(name + "\tfield\t" + field.fieldName().stringValue() + "\t" + signature + "\t" + required);
        }
    }

    /**
     * 提取运行时保留的声明注解。
     *
     * @param element 控制器或方法
     * @return 可见注解
     */
    private static List<Annotation> getAnnotations(AttributedElement element) {
        return element.findAttribute(Attributes.runtimeVisibleAnnotations())
                .map(RuntimeVisibleAnnotationsAttribute::annotations).orElseGet(List::of);
    }

    /**
     * 读取类级路径和单个方法映射。
     *
     * @param controller 控制器元数据
     * @param routes 输出路由
     */
    private static void collectRoutes(ClassModel controller, List<String> routes) {
        String prefix = getAnnotations(controller).stream()
                .filter(item -> item.className().equalsString(SPRING + "RequestMapping;"))
                .map(PluginRoutes::getValue).findFirst().orElse("");
        for (MethodModel method : controller.methods()) {
            String permission = "";
            String verb = "";
            String path = "";
            for (Annotation annotation : getAnnotations(method)) {
                String name = annotation.className().stringValue();
                if (name.equals("Lcom/whim/satoken/annotation/SystemCheckPermission;")) {
                    permission = getValue(annotation);
                } else if (name.matches(SPRING + "(Get|Post|Put|Delete|Patch)Mapping;")) {
                    if (!verb.isEmpty() || method.methodTypeSymbol().parameterCount() > 1) {
                        throw new IllegalArgumentException("操作只允许一个请求映射和至多一个请求对象");
                    }
                    verb = name.substring(SPRING.length(), name.length() - 8).toUpperCase(Locale.ROOT);
                    path = prefix + getValue(annotation);
                }
            }
            if (!verb.isEmpty()) {
                routes.add(controller.thisClass().asSymbol().displayName() + "." + method.methodName().stringValue()
                        + "\t" + verb + "\t" + path + "\t" + permission + "\t"
                        + method.findAttribute(Attributes.signature()).map(SignatureAttribute::signature)
                        .orElse(method.methodType()).stringValue());
            }
        }
    }

    /**
     * 提取路由或权限的唯一字符串值，拒绝多路径和其他匹配条件。
     *
     * @param annotation 映射或权限注解
     * @return 声明的字符串
     */
    private static String getValue(Annotation annotation) {
        if (annotation.elements().size() == 1 && List.of("value", "path")
                .contains(annotation.elements().getFirst().name().stringValue())) {
            AnnotationValue argument = annotation.elements().getFirst().value();
            if (argument instanceof AnnotationValue.OfArray array && array.values().size() == 1) {
                argument = array.values().getFirst();
            }
            if (argument instanceof AnnotationValue.OfString literal && !literal.stringValue().isBlank()
                    && literal.stringValue().chars().noneMatch(Character::isISOControl)) {
                return literal.stringValue();
            }
        }
        throw new IllegalArgumentException("请为路径和权限分别声明一个明确值");
    }
}
