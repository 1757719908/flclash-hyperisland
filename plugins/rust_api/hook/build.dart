import 'dart:io';

import 'package:code_assets/code_assets.dart';
import 'package:flutter_rust_bridge_hooks/flutter_rust_bridge_hooks.dart';
import 'package:setup_hooks/setup_hooks.dart';

void main(List<String> args) async {
  await build(args, (input, output) async {
    if (input.userDefines['build_assets'] == false) {
      stdout.writeln('Skipping the Rust build: user-define build_assets=false');
      return;
    }
    await FlutterRustBridgeNativeAssetsBuilder(
      cratePath: _cratePath,
      extraCargoEnvironmentVariables: {
        ..._bindgenEnvironment(input),
        ..._trimmedPathEnvironment(input),
      },
    ).run(input: input, output: output);
  });
}

const _cratePath = 'rust';

Map<String, String> _trimmedPathEnvironment(BuildInput input) {
  if (!input.config.buildCodeAssets) return const {};
  return trimmedPathEnvironment(
    checkoutDir: Directory.fromUri(input.packageRoot.resolve('../..')).path,
    toolchainDir: Directory.fromUri(input.packageRoot.resolve(_cratePath)).path,
    targetTriple: rustTargetTriple(input.config.code),
  );
}

// rquickjs runs bindgen on Android, which must load the NDK's libclang; Linux
// NDKs before r26 keep it under lib64, later ones and every macOS NDK under lib.
Map<String, String> _bindgenEnvironment(BuildInput input) {
  if (!input.config.buildCodeAssets ||
      input.config.code.targetOS != OS.android) {
    return const {};
  }
  final compiler = input.config.code.cCompiler?.compiler;
  if (compiler == null) {
    return const {};
  }
  final llvmRoot = File.fromUri(compiler).parent.parent;
  for (final name in const ['lib', 'lib64']) {
    final directory = Directory(
      '${llvmRoot.path}${Platform.pathSeparator}$name',
    );
    if (directory.existsSync() && directory.listSync().any(_isLibclang)) {
      final target = rustTargetTriple(input.config.code);
      return {
        'LIBCLANG_PATH': directory.path,
        'BINDGEN_EXTRA_CLANG_ARGS': _bindgenArguments(llvmRoot, target),
        'BINDGEN_EXTRA_CLANG_ARGS_${target.replaceAll('-', '_')}':
            _bindgenArguments(llvmRoot, target),
      };
    }
  }
  throw StateError(
    'No libclang under ${llvmRoot.path} (lib or lib64); the NDK Flutter '
    'passed cannot run bindgen for rquickjs',
  );
}

// A libclang taken from a pip wheel or a standalone LLVM build has no cc1
// resource directory next to it, so clang cannot find its own builtin headers
// (stdbool.h and friends) unless the NDK's directory is passed explicitly.
String _bindgenArguments(Directory llvmRoot, String target) {
  final root = llvmRoot.path.replaceAll('\\', '/');
  final version = _clangResourceVersion(llvmRoot);
  return '--sysroot=$root/sysroot '
      '-I$root/sysroot/usr/include/$target'
      '${version == null ? '' : ' -resource-dir=$root/lib/clang/$version'}';
}

String? _clangResourceVersion(Directory llvmRoot) {
  final resourceRoot = Directory(
    '${llvmRoot.path}${Platform.pathSeparator}lib'
    '${Platform.pathSeparator}clang',
  );
  if (!resourceRoot.existsSync()) return null;
  final versions = resourceRoot
      .listSync()
      .whereType<Directory>()
      .map((entity) => entity.uri.pathSegments.where((part) => part.isNotEmpty).last)
      .where((name) => int.tryParse(name) != null)
      .toList()
    ..sort((a, b) => int.parse(b).compareTo(int.parse(a)));
  return versions.isEmpty ? null : versions.first;
}

bool _isLibclang(FileSystemEntity entity) {
  return entity.path.split(Platform.pathSeparator).last.startsWith('libclang.');
}
