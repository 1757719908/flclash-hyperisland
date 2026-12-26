import 'dart:convert';
import 'dart:typed_data';

import 'package:dio/dio.dart';
import 'package:fl_clash/common/constant.dart';
import 'package:fl_clash/common/request.dart';
import 'package:fl_clash/enum/enum.dart';
import 'package:flutter_test/flutter_test.dart';

class _UrlAdapter implements HttpClientAdapter {
  _UrlAdapter(this.byUrl);

  final Map<String, ResponseBody Function()> byUrl;

  @override
  Future<ResponseBody> fetch(
    RequestOptions options,
    Stream<Uint8List>? requestStream,
    Future<void>? cancelFuture,
  ) async {
    final answer = byUrl['${options.uri.host}${options.uri.path}'];
    return answer == null ? ResponseBody.fromString('', 404) : answer();
  }

  @override
  void close({bool force = false}) {}
}

void main() {
  group('checkForUpdate', () {
    ResponseBody json(Object body) {
      return ResponseBody.fromString(
        jsonEncode(body),
        200,
        headers: {
          Headers.contentTypeHeader: [Headers.jsonContentType],
        },
      );
    }

    Request requestAnswering(String tag) {
      return Request()
        ..dio.httpClientAdapter = _UrlAdapter({
          'api.github.com/repos/$repository/releases/latest': () =>
              json({'tag_name': tag}),
        });
    }

    test('a HyperIsland build ignores the same upstream release', () async {
      final request = requestAnswering('v0.9.7');

      expect(
        await request.checkForUpdate(
          UpdateChannel.stable,
          installedVersion: '0.9.7',
          builtTag: 'v0.9.7-hyperisland.2',
        ),
        isNull,
      );
    });

    test('a HyperIsland build is offered a newer upstream release', () async {
      final request = requestAnswering('v0.9.8');

      expect(
        await request.checkForUpdate(
          UpdateChannel.stable,
          installedVersion: '0.9.7',
          builtTag: 'v0.9.7-hyperisland.2',
        ),
        {'tag_name': 'v0.9.8'},
      );
    });

    test('a HyperIsland build is not offered an older release', () async {
      final request = requestAnswering('v0.9.6');

      expect(
        await request.checkForUpdate(
          UpdateChannel.stable,
          installedVersion: '0.9.7',
          builtTag: 'v0.9.7-hyperisland.2',
        ),
        isNull,
      );
    });

    test(
      'an official prerelease is still offered its stable release',
      () async {
        final request = requestAnswering('v0.9.7');

        expect(
          await request.checkForUpdate(
            UpdateChannel.stable,
            installedVersion: '0.9.7',
            builtTag: 'v0.9.7-pre.1',
          ),
          {'tag_name': 'v0.9.7'},
        );
      },
    );
  });
}
