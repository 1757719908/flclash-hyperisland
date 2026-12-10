// GENERATED CODE - DO NOT MODIFY BY HAND

part of '../state.dart';

// **************************************************************************
// JsonSerializableGenerator
// **************************************************************************

_SharedState _$SharedStateFromJson(Map<String, dynamic> json) => _SharedState(
  setupParams: json['setupParams'] == null
      ? null
      : SetupParams.fromJson(json['setupParams'] as Map<String, dynamic>),
  vpnOptions: json['vpnOptions'] == null
      ? null
      : VpnOptions.fromJson(json['vpnOptions'] as Map<String, dynamic>),
  stopTip: json['stopTip'] as String,
  startTip: json['startTip'] as String,
  localNetworkTip: json['localNetworkTip'] as String,
  currentProfileName: json['currentProfileName'] as String,
  stopText: json['stopText'] as String,
  onlyStatisticsProxy: json['onlyStatisticsProxy'] as bool,
  showStopAction: json['showStopAction'] as bool? ?? true,
  islandEnable: json['islandEnable'] as bool? ?? false,
  islandGroup: json['islandGroup'] as String? ?? '',
  islandNode: json['islandNode'] as String? ?? '',
  islandNodeCount: (json['islandNodeCount'] as num?)?.toInt() ?? 0,
  islandDelay: (json['islandDelay'] as num?)?.toInt() ?? 0,
  islandColor: (json['islandColor'] as num?)?.toInt() ?? -11760129,
  mitm: json['mitm'] as bool? ?? false,
);

Map<String, dynamic> _$SharedStateToJson(_SharedState instance) =>
    <String, dynamic>{
      'setupParams': ?instance.setupParams,
      'vpnOptions': instance.vpnOptions,
      'stopTip': instance.stopTip,
      'startTip': instance.startTip,
      'localNetworkTip': instance.localNetworkTip,
      'currentProfileName': instance.currentProfileName,
      'stopText': instance.stopText,
      'onlyStatisticsProxy': instance.onlyStatisticsProxy,
      'showStopAction': instance.showStopAction,
      'islandEnable': instance.islandEnable,
      'islandGroup': instance.islandGroup,
      'islandNode': instance.islandNode,
      'islandNodeCount': instance.islandNodeCount,
      'islandDelay': instance.islandDelay,
      'islandColor': instance.islandColor,
      'mitm': instance.mitm,
    };
